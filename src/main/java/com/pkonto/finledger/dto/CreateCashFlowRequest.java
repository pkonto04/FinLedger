package com.pkonto.finledger.dto;

import com.pkonto.finledger.performance.FundCashFlowType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateCashFlowRequest(
        @NotNull LocalDate date,
        @NotNull FundCashFlowType type,

        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @Size(max = 100)
        String reference      // optional, e.g. the capital call notice number
) {
}