package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.TransferRequest;
import org.springframework.stereotype.Service;

/** Transfers with automatic retry on optimistic-lock conflicts. Not @Transactional on purpose. */
@Service
public class RetryingTransferService {

    private final TransferService transferService;
    private final OptimisticLockRetry retry;

    public RetryingTransferService(TransferService transferService, OptimisticLockRetry retry) {
        this.transferService = transferService;
        this.retry = retry;
    }

    public void transfer(TransferRequest request) {
        retry.run(() -> transferService.transfer(request));
    }
}