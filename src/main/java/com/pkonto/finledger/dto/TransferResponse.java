package com.pkonto.finledger.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferResponse(
        UUID transferReferenceId,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount
) {
    public static TransferResponse from(UUID transferReferenceId, TransferRequest request) {
        return new TransferResponse(
                transferReferenceId,
                request.getFromAccountId(),
                request.getToAccountId(),
                request.getAmount()
        );
    }
}