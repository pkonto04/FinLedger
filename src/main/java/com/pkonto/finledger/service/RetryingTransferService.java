package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.TransferRequest;
import org.springframework.stereotype.Service;
import java.util.UUID;
import com.pkonto.finledger.dto.ReversalResponse;

/** Transfers with automatic retry on optimistic-lock conflicts. Not @Transactional on purpose. */
@Service
public class RetryingTransferService {

    private final TransferService transferService;
    private final OptimisticLockRetry retry;

    public RetryingTransferService(TransferService transferService, OptimisticLockRetry retry) {
        this.transferService = transferService;
        this.retry = retry;
    }

    public UUID transfer(TransferRequest request) {
        return retry.call(() -> transferService.transfer(request));
    }
    public ReversalResponse reverse(UUID transferReferenceId) {
        return retry.call(() -> transferService.reverse(transferReferenceId));
    }
}