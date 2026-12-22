package com.pkonto.finledger.performance;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A contribution or distribution. The amount is always positive; direction comes from the type. */
public record FundCashFlow(LocalDate date, FundCashFlowType type, BigDecimal amount) {
}