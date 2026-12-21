package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.ReconciliationRun;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A past run without its items, for listing. */
public record ReconciliationRunSummary(
        Long id,
        Long accountId,
        LocalDate periodFrom,
        LocalDate periodTo,
        String fileName,
        LocalDateTime createdAt,
        boolean clean,
        int matched,
        int amountMismatches,
        int missingInLedger,
        int missingInStatement,
        BigDecimal netDifference
) {
    public static ReconciliationRunSummary from(ReconciliationRun run) {
        return new ReconciliationRunSummary(
                run.getId(),
                run.getAccountId(),
                run.getPeriodFrom(),
                run.getPeriodTo(),
                run.getFileName(),
                run.getCreatedAt(),
                run.isClean(),
                run.getMatchedCount(),
                run.getAmountMismatchCount(),
                run.getMissingInLedgerCount(),
                run.getMissingInStatementCount(),
                run.getNetDifference()
        );
    }
}