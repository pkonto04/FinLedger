package com.pkonto.finledger.fees;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * The economic terms of a fund, as in its limited partnership agreement (LPA).
 * Rates are decimal fractions: 0.02 = 2%.
 */
public record FeeTerms(
        LocalDate feeStartDate,              // management fee accrues from here (e.g. first close)
        LocalDate investmentPeriodEnd,       // last day the fee is charged on commitment
        BigDecimal investmentPeriodRate,     // e.g. 0.02 a year on committed capital
        BigDecimal postInvestmentPeriodRate, // e.g. 0.015 a year on net invested capital
        BigDecimal hurdleRate,               // preferred return, e.g. 0.08 a year, compounded
        BigDecimal carryRate,                // GP share of profit, e.g. 0.20
        BigDecimal catchUpRate               // GP share in the catch-up tier: 1.00 = full catch-up, 0 = none
) {
    public FeeTerms {
        Objects.requireNonNull(feeStartDate, "feeStartDate");
        Objects.requireNonNull(investmentPeriodEnd, "investmentPeriodEnd");
        requireFraction(investmentPeriodRate, "investmentPeriodRate");
        requireFraction(postInvestmentPeriodRate, "postInvestmentPeriodRate");
        requireFraction(hurdleRate, "hurdleRate");
        requireFraction(carryRate, "carryRate");
        requireFraction(catchUpRate, "catchUpRate");

        if (investmentPeriodEnd.isBefore(feeStartDate)) {
            throw new IllegalArgumentException("investmentPeriodEnd must not be before feeStartDate");
        }
        // A catch-up must give the GP more than its carry share, or it could never catch up
        if (catchUpRate.signum() != 0 && catchUpRate.compareTo(carryRate) <= 0) {
            throw new IllegalArgumentException("catchUpRate must be 0 (no catch-up) or greater than carryRate");
        }
    }

    private static void requireFraction(BigDecimal value, String name) {
        Objects.requireNonNull(value, name);
        if (value.signum() < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(name + " must be between 0 and 1");
        }
    }
}