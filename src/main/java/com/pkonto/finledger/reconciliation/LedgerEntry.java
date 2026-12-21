package com.pkonto.finledger.reconciliation;

import com.pkonto.finledger.enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A FinLedger transaction, reduced to what reconciliation needs. */
public record LedgerEntry(
        Long transactionId,
        LocalDate date,
        TransactionType type,
        BigDecimal amount,
        UUID transferReferenceId   // null for plain credits/debits
) {
}