package com.pkonto.finledger.fees;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Management fees for a date range, by quarter. The total is the sum of the rounded quarters. */
public record ManagementFeeSchedule(
        LocalDate from,
        LocalDate to,
        List<FeePeriod> periods,
        BigDecimal total
) {
}