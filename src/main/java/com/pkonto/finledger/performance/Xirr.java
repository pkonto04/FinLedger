package com.pkonto.finledger.performance;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Internal rate of return for irregularly dated cash flows, matching Excel's XIRR:
 * the rate r where  sum( amount_i / (1 + r)^(days_i / 365) ) = 0,
 * with days_i counted from the earliest date and a fixed 365-day year (also across leap years).
 *
 * Newton's method first (fast); bisection as a fallback (always converges once the root is bracketed).
 */
public final class Xirr {

    private static final double TOLERANCE = 1e-10;
    private static final double LOWEST_RATE = -0.999999;   // (1 + r) must stay positive
    private static final int MAX_ITERATIONS = 200;

    private Xirr() {
    }

    /** Empty if the IRR is undefined: fewer than two flows, or not both money in and money out. */
    public static OptionalDouble calculate(List<CashFlow> flows) {
        if (flows.size() < 2) {
            return OptionalDouble.empty();
        }
        boolean hasNegative = flows.stream().anyMatch(f -> f.amount().signum() < 0);
        boolean hasPositive = flows.stream().anyMatch(f -> f.amount().signum() > 0);
        if (!hasNegative || !hasPositive) {
            return OptionalDouble.empty();
        }

        LocalDate first = flows.stream().map(CashFlow::date).min(Comparator.naturalOrder()).orElseThrow();
        double[] years = new double[flows.size()];
        double[] amounts = new double[flows.size()];
        double scale = 0;
        for (int i = 0; i < flows.size(); i++) {
            years[i] = ChronoUnit.DAYS.between(first, flows.get(i).date()) / 365.0;
            amounts[i] = flows.get(i).amount().doubleValue();
            scale += Math.abs(amounts[i]);
        }

        // ---- Newton's method ----
        double rate = 0.1;
        for (int i = 0; i < 50; i++) {
            double npv = npv(rate, years, amounts);
            double slope = derivative(rate, years, amounts);
            if (!Double.isFinite(npv) || !Double.isFinite(slope) || slope == 0) {
                break;
            }
            double next = rate - npv / slope;
            if (!Double.isFinite(next) || next <= LOWEST_RATE) {
                break;
            }
            if (Math.abs(next - rate) < TOLERANCE
                    && Math.abs(npv(next, years, amounts)) < 1e-9 * scale) {
                return OptionalDouble.of(next);
            }
            rate = next;
        }

        // ---- Bisection fallback ----
        double low = LOWEST_RATE;
        double high = 1.0;
        double npvLow = npv(low, years, amounts);
        double npvHigh = npv(high, years, amounts);
        while (npvLow * npvHigh > 0 && high < 1e6) {   // widen until the root is bracketed
            high *= 2;
            npvHigh = npv(high, years, amounts);
        }
        if (npvLow * npvHigh > 0) {
            return OptionalDouble.empty();
        }
        for (int i = 0; i < MAX_ITERATIONS && high - low > TOLERANCE; i++) {
            double mid = (low + high) / 2;
            double npvMid = npv(mid, years, amounts);
            if (npvLow * npvMid <= 0) {
                high = mid;
            } else {
                low = mid;
                npvLow = npvMid;
            }
        }
        return OptionalDouble.of((low + high) / 2);
    }

    private static double npv(double rate, double[] years, double[] amounts) {
        double total = 0;
        for (int i = 0; i < amounts.length; i++) {
            total += amounts[i] / Math.pow(1 + rate, years[i]);
        }
        return total;
    }

    private static double derivative(double rate, double[] years, double[] amounts) {
        double total = 0;
        for (int i = 0; i < amounts.length; i++) {
            total -= years[i] * amounts[i] / Math.pow(1 + rate, years[i] + 1);
        }
        return total;
    }
}