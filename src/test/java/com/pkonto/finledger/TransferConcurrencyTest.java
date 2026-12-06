package com.pkonto.finledger;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import com.pkonto.finledger.service.RetryingTransferService;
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
class TransferConcurrencyTest {

    private static final int THREADS = 10;
    private static final BigDecimal START_BALANCE = new BigDecimal("500.00");
    private static final BigDecimal AMOUNT = new BigDecimal("100.00");

    @Autowired private RetryingTransferService transferService;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;

    @BeforeEach
    void cleanDatabase() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void concurrentTransfersMustNotLoseOrCreateMoney() throws Exception {
        Account from = accountRepository.save(new Account("Sender", START_BALANCE, "EUR"));
        Account to = accountRepository.save(new Account("Receiver", BigDecimal.ZERO, "EUR"));

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger failures = new AtomicInteger();

        for (int i = 0; i < THREADS; i++) {
            pool.submit(() -> {
                TransferRequest request = new TransferRequest();
                request.setFromAccountId(from.getId());
                request.setToAccountId(to.getId());
                request.setAmount(AMOUNT);

                ready.countDown();
                try {
                    start.await();              // all threads fire at the same moment
                    transferService.transfer(request);
                    successes.incrementAndGet();
                } catch (Exception e) {
                    failures.incrementAndGet(); // insufficient funds or lock conflict
                }
            });
        }

        ready.await();
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS), "Transfers did not finish in time");

        Account finalFrom = accountRepository.findById(from.getId()).orElseThrow();
        Account finalTo = accountRepository.findById(to.getId()).orElseThrow();
        BigDecimal moved = AMOUNT.multiply(BigDecimal.valueOf(successes.get()));

        // Never more successful transfers than the money allows
        // Exactly as many transfers as the money allows: 500 / 100 = 5
        assertEquals(5, successes.get(), "Expected exactly 5 successful transfers");
        // Balances must match exactly what the successful transfers say happened
        assertEquals(0, finalFrom.getBalance().compareTo(START_BALANCE.subtract(moved)),
                "Sender balance " + finalFrom.getBalance() + " but " + successes.get() + " transfers succeeded");
        assertEquals(0, finalTo.getBalance().compareTo(moved),
                "Receiver balance " + finalTo.getBalance() + " but " + successes.get() + " transfers succeeded");

        // Money is conserved across both accounts
        assertEquals(0, finalFrom.getBalance().add(finalTo.getBalance()).compareTo(START_BALANCE),
                "Money was created or destroyed");

        // Every successful transfer wrote exactly one DEBIT and one CREDIT
        assertEquals(successes.get(), transactionRepository.findAll().stream()
                .filter(t -> t.getType() == TransactionType.DEBIT).count());
        assertEquals(successes.get(), transactionRepository.findAll().stream()
                .filter(t -> t.getType() == TransactionType.CREDIT).count());
    }
}