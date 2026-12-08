package com.pkonto.finledger;

import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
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

import static com.pkonto.finledger.TestUsers.as;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FinLedgerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private AppUserRepository userRepository;

    private AppUser alice;
    private AppUser bob;

    @BeforeEach
    void setUp() {
        idempotencyKeyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
        alice = TestUsers.create(userRepository, "alice");
        bob = TestUsers.create(userRepository, "bob");
    }

    @Test
    void createAccountThroughApiShouldPersistAccountForCurrentUser() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .with(as(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "owner": "Integration User",
                                  "currency": "EUR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner").value("Integration User"))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.balance").value(0));

        assertEquals(1, accountRepository.count());

        Account account = accountRepository.findAll().getFirst();
        assertEquals("Integration User", account.getOwner());
        assertEquals(alice.getId(), account.getUserId());
    }

    @Test
    void transferThroughApiShouldMoveMoneyAndCreateTransactions() throws Exception {
        Account fromAccount = accountRepository.save(
                new Account(alice.getId(), "Alice", new BigDecimal("1000.00"), "EUR"));
        Account toAccount = accountRepository.save(
                new Account(bob.getId(), "Bob", new BigDecimal("200.00"), "EUR"));

        String requestBody = """
                {
                  "fromAccountId": %d,
                  "toAccountId": %d,
                  "amount": 300.00
                }
                """.formatted(fromAccount.getId(), toAccount.getId());

        mockMvc.perform(post("/api/transfers")
                        .with(as(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.transferReferenceId").exists());

        Account updatedFrom = accountRepository.findById(fromAccount.getId()).orElseThrow();
        Account updatedTo = accountRepository.findById(toAccount.getId()).orElseThrow();

        assertEquals(0, updatedFrom.getBalance().compareTo(new BigDecimal("700.00")));
        assertEquals(0, updatedTo.getBalance().compareTo(new BigDecimal("500.00")));
        assertEquals(2, transactionRepository.count());
    }
}