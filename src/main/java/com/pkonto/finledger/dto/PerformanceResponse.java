package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.FundInvestment;
import com.pkonto.finledger.performance.NavBasis;
import com.pkonto.finledger.performance.PerformanceMetrics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Performance of one investment as of a date.
 * irr and twr are decimal fractions (0.1582 = 15.82%), rounded to 6 places; null when undefined.
 */
public record PerformanceResponse(
        Long investmentId,
        String fundName,
        String currency,
        LocalDate asOf,
        BigDecimal commitment,
        BigDecimal paidIn,
        BigDecimal unfunded,
        BigDecimal distributed,
        BigDecimal nav,
        NavBasis navBasis,
        LocalDate lastValuationDate,
        BigDecimal totalValue,
        BigDecimal dpi,
        BigDecimal rvpi,
        BigDecimal tvpi,
        BigDecimal irr,
        BigDecimal twr
) {
    public static PerformanceResponse from(FundInvestment investment, PerformanceMetrics m) {
        BigDecimal unfunded = investment.getCommitment().subtract(m.paidIn()).max(BigDecimal.ZERO);

        return new PerformanceResponse(
                investment.getId(),
                investment.getFundName(),
                investment.getCurrency(),
                m.asOf(),
                investment.getCommitment(),
                m.paidIn(),
                unfunded,
                m.distributed(),
                m.nav(),
                m.navBasis(),
                m.lastValuationDate(),
                m.totalValue(),
                m.dpi(),
                m.rvpi(),
                m.tvpi(),
                rate(m.irr()),
                rate(m.twr()));
    }

    private static BigDecimal rate(Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}