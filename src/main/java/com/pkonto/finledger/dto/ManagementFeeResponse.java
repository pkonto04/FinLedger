package com.pkonto.finledger.dto;

import com.pkonto.finledger.fees.FeePeriod;
import com.pkonto.finledger.fees.ManagementFeeSchedule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ManagementFeeResponse(
        Long investmentId,
        String currency,
        LocalDate from,
        LocalDate to,
        BigDecimal total,
        List<FeePeriod> periods
) {
    public static ManagementFeeResponse from(Long investmentId, String currency, ManagementFeeSchedule s) {
        return new ManagementFeeResponse(investmentId, currency, s.from(), s.to(), s.total(), s.periods());
    }
}