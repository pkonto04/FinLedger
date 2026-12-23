package com.pkonto.finledger.fees;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * How an amount of distributable cash splits between LPs and the GP.
 * effectiveCarryRate = GP share of profit (null when there is no profit).
 */
public record WaterfallResult(
        LocalDate asOf,
        BigDecimal paidIn,
        BigDecimal preferredReturn,
        BigDecimal distributable,
        List<WaterfallTier> tiers,
        BigDecimal lpTotal,
        BigDecimal gpCarry,
        BigDecimal profit,
        BigDecimal effectiveCarryRate
) {
}