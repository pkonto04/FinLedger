package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.TransferRequest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Retries a transfer when it loses an optimistic-lock race.
 *
 * Deliberately NOT @Transactional: every call to transferService.transfer()
 * runs in its own new transaction, so each attempt re-reads fresh balances.
 */
@Service
public class RetryingTransferService {

    private static final int MAX_ATTEMPTS = 5;

    private final TransferService transferService;

    public RetryingTransferService(TransferService transferService) {
        this.transferService = transferService;
    }

    public void transfer(TransferRequest request) {
        for (int attempt = 1; ; attempt++) {
            try {
                transferService.transfer(request);
                return;
            } catch (OptimisticLockingFailureException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw e;   // GlobalExceptionHandler turns this into 409
                }
                backOff(attempt);
            }
        }
    }

    // Short random pause so colliding requests don't all retry at the same instant
    private void backOff(int attempt) {
        long millis = ThreadLocalRandom.current().nextLong(10, 50) * attempt;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Transfer retry interrupted", ie);
        }
    }
}