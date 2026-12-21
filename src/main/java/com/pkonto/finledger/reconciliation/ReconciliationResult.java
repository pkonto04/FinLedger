package com.pkonto.finledger.reconciliation;

import com.pkonto.finledger.enums.TransactionType;

import java.math.BigDecimal;
import java.util.List;

public record ReconciliationResult(
        List<ReconciliationItem> items,
        BigDecimal statementNet,   // credits minus debits on the statement
        BigDecimal ledgerNet       // credits minus debits in the ledger, same period
) {

    public long count(MatchStatus status) {
        return items.stream().filter(i -> i.status() == status).count();
    }

    public BigDecimal netDifference() {
        return statementNet.subtract(ledgerNet);
    }

    /** Fully reconciled: no breaks of any kind. */
    public boolean isClean() {
        return items.stream().allMatch(i -> i.status() == MatchStatus.MATCHED);
    }

    static BigDecimal signed(TransactionType type, BigDecimal amount) {
        return type == TransactionType.CREDIT ? amount : amount.negate();
    }
}