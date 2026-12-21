package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.ReconciliationRun;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A full reconciliation report: summary plus every item, breaks first. */
public record ReconciliationRunResponse(
        Long id,
        Long accountId,
        LocalDate periodFrom,
        LocalDate periodTo,
        String fileName,
        LocalDateTime createdAt,
        boolean clean,
        int statementLineCount,
        int ledgerEntryCount,
        int matched,
        int amountMismatches,
        int missingInLedger,
        int missingInStatement,
        BigDecimal statementNet,
        BigDecimal ledgerNet,
        BigDecimal netDifference,
        List<ReconciliationItemResponse> items
) {
    public static ReconciliationRunResponse from(ReconciliationRun run) {
        return new ReconciliationRunResponse(
                run.getId(),
                run.getAccountId(),
                run.getPeriodFrom(),
                run.getPeriodTo(),
                run.getFileName(),
                run.getCreatedAt(),
                run.isClean(),
                run.getStatementLineCount(),
                run.getLedgerEntryCount(),
                run.getMatchedCount(),
                run.getAmountMismatchCount(),
                run.getMissingInLedgerCount(),
                run.getMissingInStatementCount(),
                run.getStatementNet(),
                run.getLedgerNet(),
                run.getNetDifference(),
                run.getItems().stream().map(ReconciliationItemResponse::from).toList()
        );
    }
}