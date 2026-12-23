package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.InvestmentFeeTerms;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record FeeTermsResponse(
        Long investmentId,
        LocalDate feeStartDate,
        LocalDate investmentPeriodEnd,
        BigDecimal investmentPeriodRate,
        BigDecimal postInvestmentPeriodRate,
        BigDecimal hurdleRate,
        BigDecimal carryRate,
        BigDecimal catchUpRate,
        LocalDateTime updatedAt
) {
    public static FeeTermsResponse from(InvestmentFeeTerms t) {
        return new FeeTermsResponse(
                t.getInvestmentId(),
                t.getFeeStartDate(),
                t.getInvestmentPeriodEnd(),
                t.getInvestmentPeriodRate(),
                t.getPostInvestmentPeriodRate(),
                t.getHurdleRate(),
                t.getCarryRate(),
                t.getCatchUpRate(),
                t.getUpdatedAt());
    }
}