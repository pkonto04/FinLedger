package com.pkonto.finledger;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Empties every application table in one statement, so no test depends on which
 * tests ran before it. Add new tables here (and only here).
 */
final class DatabaseCleaner {

    private DatabaseCleaner() {
    }

    static void clean(JdbcTemplate jdbcTemplate) {
        // CASCADE handles foreign keys regardless of order; flyway_schema_history is left alone
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                    investment_fee_terms,
                    investment_valuations,
                    investment_cash_flows,
                    fund_investments,
                    reconciliation_items,
                    reconciliation_runs,
                    idempotency_keys,
                    transactions,
                    accounts,
                    users
                CASCADE
                """);
    }
}