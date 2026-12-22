package com.pkonto.finledger.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateValuationRequest(
        @NotNull LocalDate date,

        @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2)
        BigDecimal nav
) {
}