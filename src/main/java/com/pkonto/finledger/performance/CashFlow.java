package com.pkonto.finledger.performance;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A dated amount from the investor's point of view: negative = money paid in, positive = money received. */
public record CashFlow(LocalDate date, BigDecimal amount) {
}