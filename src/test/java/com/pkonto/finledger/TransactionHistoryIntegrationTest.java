package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
import com.pkonto.finledger.repository.TransactionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static com.pkonto.finledger.TestUsers.as;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionHistoryIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private AppUserRepository userRepository;

    private AppUser user;
    private Account account;
    private Long newestId;

    @BeforeEach
    void setUp() {
        idempotencyKeyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();

        user = TestUsers.create(userRepository, "history-user");
        account = accountRepository.save(
                new Account(user.getId(), "History User", new BigDecimal("0.00"), "EUR"));

        // 25 credits; the last one saved is the newest
        for (int i = 0; i < 25; i++) {
            Transaction saved = transactionRepository.save(
                    new Transaction(new BigDecimal("10.00"), TransactionType.CREDIT, account));
            newestId = saved.getId();
        }
    }

    @Test
    void firstPageUsesDefaultsAndShowsNewestFirst() throws Exception {
        String json = mockMvc.perform(get("/api/accounts/{id}/transactions", account.getId())
                        .with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(25))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(20))
                .andReturn().getResponse().getContentAsString();

        Number firstId = JsonPath.read(json, "$.content[0].id");
        assertEquals(newestId.longValue(), firstId.longValue());
    }

    @Test
    void secondPageHasTheRemainingRows() throws Exception {
        mockMvc.perform(get("/api/accounts/{id}/transactions", account.getId())
                        .with(as(user))
                        .param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.content.length()").value(5));
    }

    @Test
    void filterByTypeReturnsOnlyThatType() throws Exception {
        for (int i = 0; i < 3; i++) {
            transactionRepository.save(
                    new Transaction(new BigDecimal("1.00"), TransactionType.DEBIT, account));
        }

        mockMvc.perform(get("/api/accounts/{id}/transactions", account.getId())
                        .with(as(user))
                        .param("type", "DEBIT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].type").value("DEBIT"));
    }

    @Test
    void invalidPagingParametersAreRejected() throws Exception {
        mockMvc.perform(get("/api/accounts/{id}/transactions", account.getId())
                        .with(as(user))
                        .param("size", "500"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/accounts/{id}/transactions", account.getId())
                        .with(as(user))
                        .param("page", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/accounts/{id}/transactions", account.getId())
                        .with(as(user))
                        .param("type", "REFUND"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'type'"));
    }

    @Test
    void unknownAccountIsNotFound() throws Exception {
        mockMvc.perform(get("/api/accounts/{id}/transactions", 999_999L)
                        .with(as(user)))
                .andExpect(status().isNotFound());
    }
}