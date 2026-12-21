package com.pkonto.finledger.reconciliation;

import java.util.List;

/** The uploaded statement is invalid. Carries every problem found, each with its line number. */
public class StatementParseException extends RuntimeException {

    private final List<String> errors;

    public StatementParseException(List<String> errors) {
        super("Statement file is invalid: " + String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}