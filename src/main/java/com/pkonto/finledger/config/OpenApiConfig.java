package com.pkonto.finledger.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI finLedgerOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("FinLedger API")
                        .version("1.0")
                        .description(
                                "REST API for managing financial accounts, " +
                                        "credit/debit transactions and account-to-account transfers."
                        ));
    }
}