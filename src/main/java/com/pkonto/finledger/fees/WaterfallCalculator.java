package com.pkonto.finledger.fees;

import com.pkonto.finledger.performance.FundCashFlow;
import com.pkonto.finledger.performance.FundCashFlowType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * European (whole-fund) distribution waterfall:
 *   1. Return of capital     100% LP  until paid-in capital is returned
 *   2. Preferred return      100% LP  until the hurdle is met
 *   3. GP catch-up           catch-up rate to GP until GP has carry% of all profit paid so far
 *   4. Carried interest      (1 - carry) LP / carry GP on the rest
 *
 * Preferred return: each contribution compounds at the hurdle rate from its call date to the
 * as-of date (ACT/365). Simplification: interim distributions do not stop the accrual.
 */
public class WaterfallCalculator {

    private static final int CENTS = 2;

    public WaterfallResult calculate(List<FundCashFlow> cashFlows, BigDecimal distributable,
                                     LocalDate asOf, FeeTerms terms) {

        List<FundCashFlow> contributions = cashFlows.stream()
                .filter(f -> f.type() == FundCashFlowType.CONTRIBUTION && !f.date().isAfter(asOf))
                .toList();

        BigDecimal paidIn = contributions.stream()
                .map(FundCashFlow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal preferredReturn = preferredReturn(contributions, asOf, terms.hurdleRate());
        BigDecimal remaining = distributable;

        // 1. Return of capital
        BigDecimal returnOfCapital = remaining.min(paidIn);
        remaining = remaining.subtract(returnOfCapital);

        // 2. Preferred return
        BigDecimal preferredPaid = remaining.min(preferredReturn);
        remaining = remaining.subtract(preferredPaid);

        // 3. GP catch-up: only once the full preferred return has been paid
        BigDecimal catchUpTarget = BigDecimal.ZERO;
        if (terms.catchUpRate().signum() > 0 && preferredPaid.compareTo(preferredReturn) == 0) {
            // GP must end with carry x (pref + catch-up): catch-up = carry x pref / (catchUpRate - carry)
            catchUpTarget = terms.carryRate().multiply(preferredReturn)
                    .divide(terms.catchUpRate().subtract(terms.carryRate()), CENTS, RoundingMode.HALF_UP);
        }
        BigDecimal catchUp = remaining.min(catchUpTarget);
        remaining = remaining.subtract(catchUp);
        BigDecimal gpCatchUp = catchUp.multiply(terms.catchUpRate()).setScale(CENTS, RoundingMode.HALF_UP);
        BigDecimal lpCatchUp = catchUp.subtract(gpCatchUp);

        // 4. Split the rest
        BigDecimal gpSplit = remaining.multiply(terms.carryRate()).setScale(CENTS, RoundingMode.HALF_UP);
        BigDecimal lpSplit = remaining.subtract(gpSplit);

        List<WaterfallTier> tiers = List.of(
                new WaterfallTier(WaterfallTierType.RETURN_OF_CAPITAL, returnOfCapital, BigDecimal.ZERO),
                new WaterfallTier(WaterfallTierType.PREFERRED_RETURN, preferredPaid, BigDecimal.ZERO),
                new WaterfallTier(WaterfallTierType.GP_CATCH_UP, lpCatchUp, gpCatchUp),
                new WaterfallTier(WaterfallTierType.CARRIED_INTEREST_SPLIT, lpSplit, gpSplit));

        BigDecimal gpCarry = gpCatchUp.add(gpSplit);
        BigDecimal lpTotal = distributable.subtract(gpCarry);   // every cent is allocated
        BigDecimal profit = distributable.subtract(paidIn);
        BigDecimal effectiveCarryRate = profit.signum() > 0
                ? gpCarry.divide(profit, 4, RoundingMode.HALF_UP)
                : null;

        return new WaterfallResult(asOf, paidIn, preferredReturn, distributable, tiers,
                lpTotal, gpCarry, profit, effectiveCarryRate);
    }

    /** Sum of contribution x ((1 + hurdle)^(days/365) - 1), rounded to cents. */
    static BigDecimal preferredReturn(List<FundCashFlow> contributions, LocalDate asOf, BigDecimal hurdleRate) {
        double hurdle = hurdleRate.doubleValue();
        BigDecimal total = BigDecimal.ZERO;
        for (FundCashFlow c : contributions) {
            double years = ChronoUnit.DAYS.between(c.date(), asOf) / 365.0;
            BigDecimal growth = BigDecimal.valueOf(Math.pow(1 + hurdle, years) - 1);
            total = total.add(c.amount().multiply(growth));
        }
        return total.setScale(CENTS, RoundingMode.HALF_UP);
    }
}