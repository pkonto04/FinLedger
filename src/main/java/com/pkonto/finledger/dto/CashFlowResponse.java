package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.InvestmentCashFlow;
import com.pkonto.finledger.performance.FundCashFlowType;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CashFlowResponse(
        Long id,
        LocalDate date,
        FundCashFlowType type,
        BigDecimal amount,
        String reference
) {
    public static CashFlowResponse from(InvestmentCashFlow flow) {
        return new CashFlowResponse(
                flow.getId(), flow.getFlowDate(), flow.getType(), flow.getAmount(), flow.getReference());
    }
}