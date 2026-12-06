package com.pkonto.finledger;

import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import com.pkonto.finledger.service.OptimisticLockRetry;
import com.pkonto.finledger.service.TransactionService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class DebitConcurrencyTest {

    private static final int THREADS = 10;
    private static final BigDecimal START_BALANCE = new BigDecimal("500.00");
    private static final BigDecimal AMOUNT = new BigDecimal("100.00");

    @Autowired private TransactionService transactionService;
    @Autowired private OptimisticLockRetry retry;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;

    @BeforeEach
    void cleanDatabase() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void concurrentDebitsMustNotOverdrawAccount() throws Exception {
        Account account = accountRepository.save(new Account("Spender", START_BALANCE, "EUR"));

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();

        for (int i = 0; i < THREADS; i++) {
            pool.submit(() -> {
                CreateTransactionRequest request = new CreateTransactionRequest();
                request.setAmount(AMOUNT);
                request.setType(TransactionType.DEBIT);

                ready.countDown();
                try {
                    start.await();
                    // Same path as the controller: retry wrapper around the service
                    retry.call(() -> transactionService.createTransaction(account.getId(), request));
                    successes.incrementAndGet();
                } catch (Exception e) {
                    // expected for the 5 that hit "Insufficient funds"
                }
            });
        }

        ready.await();
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS), "Debits did not finish in time");

        Account finalAccount = accountRepository.findById(account.getId()).orElseThrow();

        assertEquals(5, successes.get(), "Expected exactly 5 successful debits");
        assertEquals(0, finalAccount.getBalance().compareTo(BigDecimal.ZERO),
                "Balance should be exactly 0 but was " + finalAccount.getBalance());
        assertEquals(5, transactionRepository.count(), "Expected exactly 5 DEBIT rows");
    }
}