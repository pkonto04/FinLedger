package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.ReconciliationRunItem;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.reconciliation.MatchMethod;
import com.pkonto.finledger.reconciliation.MatchStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ReconciliationItemResponse(
        MatchStatus status,
        MatchMethod method,
        Integer statementLineNumber,
        String statementExternalId,
        LocalDate statementValueDate,
        TransactionType statementType,
        BigDecimal statementAmount,
        String statementReference,
        Long ledgerTransactionId,
        LocalDate ledgerDate,
        TransactionType ledgerType,
        BigDecimal ledgerAmount,
        BigDecimal difference
) {
    public static ReconciliationItemResponse from(ReconciliationRunItem item) {
        return new ReconciliationItemResponse(
                item.getStatus(),
                item.getMethod(),
                item.getStatementLineNumber(),
                item.getStatementExternalId(),
                item.getStatementValueDate(),
                item.getStatementType(),
                item.getStatementAmount(),
                item.getStatementReference(),
                item.getLedgerTransactionId(),
                item.getLedgerDate(),
                item.getLedgerType(),
                item.getLedgerAmount(),
                item.getDifference()
        );
    }
}