package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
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
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdempotencyIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;

    private Account from;
    private Account to;

    @BeforeEach
    void setUp() {
        idempotencyKeyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        from = accountRepository.save(new Account("Sender", new BigDecimal("1000.00"), "EUR"));
        to = accountRepository.save(new Account("Receiver", new BigDecimal("200.00"), "EUR"));
    }

    private String body(String amount) {
        return """
                { "fromAccountId": %d, "toAccountId": %d, "amount": %s }
                """.formatted(from.getId(), to.getId(), amount);
    }

    @Test
    void sameKeyTwiceMovesMoneyOnceAndReturnsSameResult() throws Exception {
        MvcResult first = mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("300.00")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andReturn();

        MvcResult second = mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("300.00")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        String firstRef = JsonPath.read(first.getResponse().getContentAsString(), "$.transferReferenceId");
        String secondRef = JsonPath.read(second.getResponse().getContentAsString(), "$.transferReferenceId");
        assertEquals(firstRef, secondRef);

        // Money moved exactly once
        assertEquals(0, accountRepository.findById(from.getId()).orElseThrow()
                .getBalance().compareTo(new BigDecimal("700.00")));
        assertEquals(0, accountRepository.findById(to.getId()).orElseThrow()
                .getBalance().compareTo(new BigDecimal("500.00")));
        assertEquals(2, transactionRepository.count());

        // Both legs share the reference ID
        List<Transaction> legs = transactionRepository.findByTransferReferenceId(UUID.fromString(firstRef));
        assertEquals(2, legs.size());
        assertTrue(legs.stream().anyMatch(t -> t.getType() == TransactionType.DEBIT));
        assertTrue(legs.stream().anyMatch(t -> t.getType() == TransactionType.CREDIT));
    }

    @Test
    void sameKeyWithDifferentRequestIsRejected() throws Exception {
        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-456")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("300.00")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-456")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("999.00")))
                .andExpect(status().is(422));

        assertEquals(2, transactionRepository.count());
    }

    @Test
    void failedTransferFreesTheKey() throws Exception {
        // Insufficient funds: fails, nothing moves
        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-789")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5000.00")))
                .andExpect(status().isBadRequest());

        assertTrue(idempotencyKeyRepository.findByIdempotencyKey("key-789").isEmpty());

        // Same key again: a fresh attempt (same honest error), not a stuck 409
        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-789")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5000.00")))
                .andExpect(status().isBadRequest());

        assertEquals(0, transactionRepository.count());
    }
}