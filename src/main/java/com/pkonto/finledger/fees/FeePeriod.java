package com.pkonto.finledger.fees;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One line of a fee schedule: usually a calendar quarter, shorter at the edges of the requested range. */
public record FeePeriod(
        LocalDate start,
        LocalDate end,
        int chargeableDays,   // days on or after the fee start date
        BigDecimal amount     // rounded to cents
) {
}