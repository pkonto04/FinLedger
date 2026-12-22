package com.pkonto.finledger.performance;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Performance of one investment as of a date. Multiples are null when nothing has been paid in;
 * irr and twr are null when they are mathematically undefined.
 */
public record PerformanceMetrics(
        LocalDate asOf,
        BigDecimal paidIn,
        BigDecimal distributed,
        BigDecimal nav,
        NavBasis navBasis,
        LocalDate lastValuationDate,
        BigDecimal totalValue,
        BigDecimal dpi,
        BigDecimal rvpi,
        BigDecimal tvpi,
        Double irr,
        Double twr
) {
}