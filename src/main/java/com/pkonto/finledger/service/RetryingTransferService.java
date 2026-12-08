package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.ReversalResponse;
import com.pkonto.finledger.dto.TransferRequest;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Transfers and reversals with automatic retry on optimistic-lock conflicts. Not @Transactional on purpose. */
@Service
public class RetryingTransferService {

    private final TransferService transferService;
    private final OptimisticLockRetry retry;

    public RetryingTransferService(TransferService transferService, OptimisticLockRetry retry) {
        this.transferService = transferService;
        this.retry = retry;
    }

    public UUID transfer(Long userId, TransferRequest request) {
        return retry.call(() -> transferService.transfer(userId, request));
    }

    public ReversalResponse reverse(Long userId, UUID transferReferenceId) {
        return retry.call(() -> transferService.reverse(userId, transferReferenceId));
    }
}