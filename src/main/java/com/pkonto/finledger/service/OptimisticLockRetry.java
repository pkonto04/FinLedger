package com.pkonto.finledger.service;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Runs an action and retries it when it loses an optimistic-lock race.
 *
 * The action must start its OWN transaction (e.g. call a @Transactional
 * method on another bean), and the caller must NOT be @Transactional,
 * so that every attempt re-reads fresh data.
 */
@Component
public class OptimisticLockRetry {

    private static final int MAX_ATTEMPTS = 5;

    public <T> T call(Supplier<T> action) {
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (OptimisticLockingFailureException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw e;   // GlobalExceptionHandler turns this into 409
                }
                backOff(attempt);
            }
        }
    }

    public void run(Runnable action) {
        call(() -> {
            action.run();
            return null;
        });
    }

    // Short random pause so colliding requests don't all retry at the same instant
    private void backOff(int attempt) {
        long millis = ThreadLocalRandom.current().nextLong(10, 50) * attempt;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Retry interrupted", ie);
        }
    }
}