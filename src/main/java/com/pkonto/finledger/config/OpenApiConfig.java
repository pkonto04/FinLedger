package com.pkonto.finledger.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI finLedgerOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("FinLedger API")
                        .version("1.0")
                        .description(
                                "REST API for managing financial accounts, " +
                                        "credit/debit transactions, transfers and reversals. " +
                                        "Log in via /api/auth/login, then click Authorize and paste the token."
                        ))
                // Adds the "Authorize" button to Swagger UI
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}