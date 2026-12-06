package com.pkonto.finledger.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record ReversalResponse(
        UUID reversalReferenceId,
        UUID originalTransferReferenceId,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount
) {
}