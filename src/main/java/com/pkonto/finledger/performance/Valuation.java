package com.pkonto.finledger.performance;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The fund's reported net asset value of the investment at the end of a date. */
public record Valuation(LocalDate date, BigDecimal nav) {
}