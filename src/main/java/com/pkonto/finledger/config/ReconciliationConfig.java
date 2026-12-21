package com.pkonto.finledger.config;

import com.pkonto.finledger.reconciliation.ReconciliationEngine;
import com.pkonto.finledger.reconciliation.StatementCsvParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ReconciliationConfig {

    @Bean
    public ReconciliationEngine reconciliationEngine(
            @Value("${finledger.reconciliation.date-tolerance-days:2}") int dateToleranceDays) {
        return new ReconciliationEngine(dateToleranceDays);
    }

    @Bean
    public StatementCsvParser statementCsvParser() {
        return new StatementCsvParser();
    }
}