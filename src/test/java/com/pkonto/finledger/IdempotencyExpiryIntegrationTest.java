package com.pkonto.finledger;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.entity.IdempotencyKey;
import com.pkonto.finledger.enums.IdempotencyStatus;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import com.pkonto.finledger.service.IdempotencyKeyCleanup;
import com.pkonto.finledger.service.IdempotentTransferService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class IdempotencyExpiryIntegrationTest {

    @Autowired private IdempotentTransferService idempotentTransferService;
    @Autowired private IdempotencyKeyCleanup cleanup;
    @Autowired private IdempotencyKeyRepository keyRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private AppUserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PlatformTransactionManager transactionManager;

    private AppUser user;
    private Long userId;
    private Account from;
    private Account to;
    private TransferRequest request;

    @BeforeEach
    void setUp() {
        keyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
        user = TestUsers.create(userRepository, "expiry-user");
        userId = user.getId();
        from = accountRepository.save(new Account(userId, "Sender", new BigDecimal("1000.00"), "EUR"));
        to = accountRepository.save(new Account(userId, "Receiver", new BigDecimal("200.00"), "EUR"));
        request = transferRequest("300.00");
    }

    private TransferRequest transferRequest(String amount) {
        TransferRequest r = new TransferRequest();
        r.setFromAccountId(from.getId());
        r.setToAccountId(to.getId());
        r.setAmount(new BigDecimal(amount));
        return r;
    }

    // Pretend a key was created some time ago
    private void age(String key, Duration age) {
        jdbcTemplate.update(
                "update idempotency_keys set created_at = ? where idempotency_key = ?",
                Timestamp.valueOf(LocalDateTime.now().minus(age)), key);
    }

    // Simulate a request that claimed a key and then crashed
    private IdempotencyKey abandonedClaim(String key, TransferRequest r, Duration age) {
        IdempotencyKey saved = keyRepository.save(
                new IdempotencyKey(userId, key, IdempotentTransferService.hash(r)));
        age(key, age);
        return saved;
    }

    private BigDecimal balance(Account a) {
        return accountRepository.findById(a.getId()).orElseThrow().getBalance();
    }

    private void assertMovedOnce() {
        assertEquals(0, balance(from).compareTo(new BigDecimal("700.00")));
        assertEquals(0, balance(to).compareTo(new BigDecimal("500.00")));
        assertEquals(2, transactionRepository.count());
    }

    @Test
    void staleInProgressKeyIsTakenOverAndTransferRunsOnce() {
        abandonedClaim("crashed-1", request, Duration.ofMinutes(10));

        var result = idempotentTransferService.transfer(userId, "crashed-1", request);

        assertFalse(result.replayed());
        assertMovedOnce();
        assertEquals(IdempotencyStatus.COMPLETED,
                keyRepository.findByUserIdAndIdempotencyKey(userId, "crashed-1").orElseThrow().getStatus());

        // A later retry now replays instead of moving money again
        assertTrue(idempotentTransferService.transfer(userId, "crashed-1", request).replayed());
        assertMovedOnce();
    }

    @Test
    void recentInProgressKeyIsStillRejected() {
        abandonedClaim("busy-1", request, Duration.ofSeconds(10));

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> idempotentTransferService.transfer(userId, "busy-1", request));

        assertEquals(409, e.getStatusCode().value());
        assertEquals(0, transactionRepository.count());
    }

    @Test
    void staleKeyWithDifferentRequestIsStillRejected() {
        abandonedClaim("crashed-2", request, Duration.ofMinutes(10));

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> idempotentTransferService.transfer(userId, "crashed-2", transferRequest("999.00")));

        assertEquals(422, e.getStatusCode().value());
        assertEquals(0, transactionRepository.count());
    }

    @Test
    void takenOverClaimCanNeverComplete() {
        // The fencing token check, at repository level
        UUID oldToken = abandonedClaim("fenced-1", request, Duration.ofMinutes(10)).getClaimToken();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        LocalDateTime now = LocalDateTime.now();

        Integer takenOver = tx.execute(s -> keyRepository.takeOverStale(
                userId, "fenced-1", UUID.randomUUID(), now, now.minusMinutes(5)));
        assertEquals(1, takenOver);

        // The slow original request wakes up and tries to complete with its old token
        Integer completed = tx.execute(s -> keyRepository.completeIfOwned(
                "fenced-1", oldToken, UUID.randomUUID()));
        assertEquals(0, completed);
    }

    @Test
    void concurrentDuplicateRequestsMoveMoneyOnce() throws Exception {
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger executed = new AtomicInteger();
        AtomicInteger replayedOrRejected = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    var result = idempotentTransferService.transfer(userId, "dup-1", request);
                    if (result.replayed()) {
                        replayedOrRejected.incrementAndGet();
                    } else {
                        executed.incrementAndGet();
                    }
                } catch (ResponseStatusException e) {
                    replayedOrRejected.incrementAndGet();   // 409: still being processed
                } catch (Exception e) {
                    // unexpected: leaves counts short so the assertions fail
                }
            });
        }

        ready.await();
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));

        assertEquals(1, executed.get(), "Exactly one request may execute the transfer");
        assertEquals(threads - 1, replayedOrRejected.get());
        assertMovedOnce();
    }

    @Test
    void cleanupDeletesOnlyExpiredKeys() {
        keyRepository.save(new IdempotencyKey(userId, "old-1", "hash"));
        age("old-1", Duration.ofHours(25));
        keyRepository.save(new IdempotencyKey(userId, "new-1", "hash"));

        assertEquals(1, cleanup.deleteExpiredKeys());

        assertTrue(keyRepository.findByUserIdAndIdempotencyKey(userId, "old-1").isEmpty());
        assertTrue(keyRepository.findByUserIdAndIdempotencyKey(userId, "new-1").isPresent());
    }
}