package com.pkonto.finledger.reconciliation;

import java.math.BigDecimal;

/*One row per reconciliation report
* statementLine is null for MISSING_IN_STATEMENT-ledgerEntry is null for MISSING_IN_LEDGER*/

    public record ReconciliationItem(
    MatchStatus status,
    MatchMethod method,
    StatementLine statementLine,
    LedgerEntry ledgerEntry,
    BigDecimal difference       //statement amount minus ledger amount
    ){}


