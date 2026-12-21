package com.pkonto.finledger.reconciliation;

import com.pkonto.finledger.enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One line of an external (custodian) statement. */
public record StatementLine(
        int lineNumber,          // position in the uploaded file, for error messages and reports
        String externalId,       // the custodian's own id for the line
        LocalDate valueDate,
        TransactionType type,
        BigDecimal amount,       // always positive; direction comes from type
        String reference         // optional: may carry a FinLedger transferReferenceId
) {
}