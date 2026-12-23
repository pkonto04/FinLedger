package com.pkonto.finledger.config;

import com.pkonto.finledger.fees.ManagementFeeCalculator;
import com.pkonto.finledger.fees.WaterfallCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeeConfig {

    @Bean
    public ManagementFeeCalculator managementFeeCalculator() {
        return new ManagementFeeCalculator();
    }

    @Bean
    public WaterfallCalculator waterfallCalculator() {
        return new WaterfallCalculator();
    }
}