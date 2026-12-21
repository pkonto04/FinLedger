package com.pkonto.finledger.reconciliation;

public enum MatchStatus {
    MATCHED,
    AMOUNT_MISMATCH,
    MISSING_IN_LEDGER,
    MISSING_IN_STATEMENT
}
