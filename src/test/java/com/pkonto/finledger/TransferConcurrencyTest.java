package com.pkonto.finledger;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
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
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private AppUserRepository userRepository;

    private AppUser sender;
    private AppUser receiver;

    @BeforeEach
    void cleanDatabase() {
        idempotencyKeyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
        sender = TestUsers.create(userRepository, "sender");
        receiver = TestUsers.create(userRepository, "receiver");
    }

    @Test
    void concurrentTransfersMustNotLoseOrCreateMoney() throws Exception {
        Account from = accountRepository.save(new Account(sender.getId(), "Sender", START_BALANCE, "EUR"));
        Account to = accountRepository.save(new Account(receiver.getId(), "Receiver", BigDecimal.ZERO, "EUR"));

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();

        for (int i = 0; i < THREADS; i++) {
            pool.submit(() -> {
                TransferRequest request = new TransferRequest();
                request.setFromAccountId(from.getId());
                request.setToAccountId(to.getId());
                request.setAmount(AMOUNT);

                ready.countDown();
                try {
                    start.await();              // all threads fire at the same moment
                    transferService.transfer(sender.getId(), request);
                    successes.incrementAndGet();
                } catch (Exception e) {
                    // expected for the transfers that hit "Insufficient funds"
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

        // Exactly as many transfers as the money allows: 500 / 100 = 5
        assertEquals(5, successes.get(), "Expected exactly 5 successful transfers");

        assertEquals(0, finalFrom.getBalance().compareTo(START_BALANCE.subtract(moved)),
                "Sender balance " + finalFrom.getBalance() + " but " + successes.get() + " transfers succeeded");
        assertEquals(0, finalTo.getBalance().compareTo(moved),
                "Receiver balance " + finalTo.getBalance() + " but " + successes.get() + " transfers succeeded");
        assertEquals(0, finalFrom.getBalance().add(finalTo.getBalance()).compareTo(START_BALANCE),
                "Money was created or destroyed");

        assertEquals(successes.get(), transactionRepository.findAll().stream()
                .filter(t -> t.getType() == TransactionType.DEBIT).count());
        assertEquals(successes.get(), transactionRepository.findAll().stream()
                .filter(t -> t.getType() == TransactionType.CREDIT).count());
    }
}