package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.FundInvestment;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InvestmentResponse(
        Long id,
        String fundName,
        String currency,
        BigDecimal commitment,
        LocalDateTime createdAt
) {
    public static InvestmentResponse from(FundInvestment investment) {
        return new InvestmentResponse(
                investment.getId(),
                investment.getFundName(),
                investment.getCurrency(),
                investment.getCommitment(),
                investment.getCreatedAt());
    }
}