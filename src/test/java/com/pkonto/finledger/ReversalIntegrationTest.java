package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
import com.pkonto.finledger.repository.TransactionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static com.pkonto.finledger.TestUsers.as;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReversalIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private AppUserRepository userRepository;

    private AppUser alice;
    private Account from;
    private Account to;

    @BeforeEach
    void setUp() {
        idempotencyKeyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
        alice = TestUsers.create(userRepository, "alice");
        // Both accounts belong to Alice, so she can also spend from the receiving one
        from = accountRepository.save(new Account(alice.getId(), "Sender", new BigDecimal("1000.00"), "EUR"));
        to = accountRepository.save(new Account(alice.getId(), "Receiver", new BigDecimal("200.00"), "EUR"));
    }

    private String transfer(String amount) throws Exception {
        String body = """
                { "fromAccountId": %d, "toAccountId": %d, "amount": %s }
                """.formatted(from.getId(), to.getId(), amount);

        String response = mockMvc.perform(post("/api/transfers")
                        .with(as(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return JsonPath.read(response, "$.transferReferenceId");
    }

    private BigDecimal balance(Account account) {
        return accountRepository.findById(account.getId()).orElseThrow().getBalance();
    }

    @Test
    void reversalRestoresBalancesAndKeepsHistory() throws Exception {
        String originalRef = transfer("300.00");

        String response = mockMvc.perform(post("/api/transfers/{ref}/reversal", originalRef)
                        .with(as(alice)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalTransferReferenceId").value(originalRef))
                .andExpect(jsonPath("$.fromAccountId").value(to.getId()))
                .andExpect(jsonPath("$.toAccountId").value(from.getId()))
                .andReturn().getResponse().getContentAsString();

        assertEquals(0, balance(from).compareTo(new BigDecimal("1000.00")));
        assertEquals(0, balance(to).compareTo(new BigDecimal("200.00")));
        assertEquals(4, transactionRepository.count());

        String reversalRef = JsonPath.read(response, "$.reversalReferenceId");
        List<Transaction> reversalLegs =
                transactionRepository.findByTransferReferenceId(UUID.fromString(reversalRef));
        assertEquals(2, reversalLegs.size());
        assertTrue(reversalLegs.stream().allMatch(t ->
                UUID.fromString(originalRef).equals(t.getReversesTransferReferenceId())));
    }

    @Test
    void transferCannotBeReversedTwice() throws Exception {
        String originalRef = transfer("300.00");

        mockMvc.perform(post("/api/transfers/{ref}/reversal", originalRef).with(as(alice)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/transfers/{ref}/reversal", originalRef).with(as(alice)))
                .andExpect(status().isConflict());

        assertEquals(4, transactionRepository.count());
    }

    @Test
    void reversalOfUnknownTransferIsNotFound() throws Exception {
        mockMvc.perform(post("/api/transfers/{ref}/reversal", UUID.randomUUID()).with(as(alice)))
                .andExpect(status().isNotFound());
    }

    @Test
    void reversalCannotItselfBeReversed() throws Exception {
        String originalRef = transfer("300.00");

        String response = mockMvc.perform(post("/api/transfers/{ref}/reversal", originalRef)
                        .with(as(alice)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String reversalRef = JsonPath.read(response, "$.reversalReferenceId");

        mockMvc.perform(post("/api/transfers/{ref}/reversal", reversalRef).with(as(alice)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reversalFailsWhenReceiverAlreadySpentTheMoney() throws Exception {
        String originalRef = transfer("300.00");   // receiver now has 500

        mockMvc.perform(post("/api/accounts/{id}/transactions", to.getId())
                        .with(as(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 450.00, "type": "DEBIT" }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/transfers/{ref}/reversal", originalRef).with(as(alice)))
                .andExpect(status().isBadRequest());

        assertEquals(0, balance(to).compareTo(new BigDecimal("50.00")));
        assertEquals(0, balance(from).compareTo(new BigDecimal("700.00")));
    }
}