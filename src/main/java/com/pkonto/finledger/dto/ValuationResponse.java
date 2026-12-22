package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.InvestmentValuation;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ValuationResponse(
        Long id,
        LocalDate date,
        BigDecimal nav
) {
    public static ValuationResponse from(InvestmentValuation valuation) {
        return new ValuationResponse(valuation.getId(), valuation.getValuationDate(), valuation.getNav());
    }
}