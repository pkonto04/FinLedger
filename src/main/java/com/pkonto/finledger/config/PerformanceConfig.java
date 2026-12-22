package com.pkonto.finledger.config;

import com.pkonto.finledger.performance.PerformanceCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PerformanceConfig {

    @Bean
    public PerformanceCalculator performanceCalculator() {
        return new PerformanceCalculator();
    }
}