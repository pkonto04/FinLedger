package com.pkonto.finledger.performance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Private-markets performance from cash flows and valuations, as of a date:
 * paid-in, distributed, NAV (rolled forward), DPI, RVPI, TVPI, IRR (XIRR) and TWR (linked Modified Dietz).
 *
 * Pure and stateless: no database, no Spring.
 */
public class PerformanceCalculator {

    private static final int MULTIPLE_SCALE = 4;

    public PerformanceMetrics calculate(List<FundCashFlow> cashFlows, List<Valuation> valuations, LocalDate asOf) {

        // Only what was known on the as-of date
        List<FundCashFlow> flows = cashFlows.stream()
                .filter(f -> !f.date().isAfter(asOf))
                .sorted(Comparator.comparing(FundCashFlow::date))
                .toList();
        List<Valuation> values = valuations.stream()
                .filter(v -> !v.date().isAfter(asOf))
                .sorted(Comparator.comparing(Valuation::date))
                .toList();

        BigDecimal paidIn = sum(flows, FundCashFlowType.CONTRIBUTION);
        BigDecimal distributed = sum(flows, FundCashFlowType.DISTRIBUTION);

        // ---- NAV as of the date ----
        BigDecimal nav;
        NavBasis basis;
        LocalDate lastValuationDate = null;

        if (!values.isEmpty()) {
            Valuation last = values.getLast();
            lastValuationDate = last.date();

            // Cash flows after the valuation change what the investment is worth
            List<FundCashFlow> since = flows.stream().filter(f -> f.date().isAfter(last.date())).toList();
            BigDecimal net = sum(since, FundCashFlowType.CONTRIBUTION)
                    .subtract(sum(since, FundCashFlowType.DISTRIBUTION));

            nav = last.nav().add(net).max(BigDecimal.ZERO);
            basis = since.isEmpty() ? NavBasis.VALUATION : NavBasis.ROLLED_FORWARD;
        } else {
            nav = paidIn.subtract(distributed).max(BigDecimal.ZERO);
            basis = NavBasis.COST;
        }

        BigDecimal totalValue = distributed.add(nav);

        // ---- Multiples ----
        BigDecimal dpi = null, rvpi = null, tvpi = null;
        if (paidIn.signum() > 0) {
            dpi = distributed.divide(paidIn, MULTIPLE_SCALE, RoundingMode.HALF_UP);
            rvpi = nav.divide(paidIn, MULTIPLE_SCALE, RoundingMode.HALF_UP);
            tvpi = totalValue.divide(paidIn, MULTIPLE_SCALE, RoundingMode.HALF_UP);
        }

        // ---- IRR: contributions out, distributions in, plus NAV as if received on the as-of date ----
        List<CashFlow> irrFlows = new ArrayList<>();
        for (FundCashFlow f : flows) {
            irrFlows.add(new CashFlow(f.date(),
                    f.type() == FundCashFlowType.CONTRIBUTION ? f.amount().negate() : f.amount()));
        }
        if (nav.signum() > 0) {
            irrFlows.add(new CashFlow(asOf, nav));
        }
        OptionalDouble irr = Xirr.calculate(irrFlows);

        Double twr = linkedModifiedDietz(flows, values);

        return new PerformanceMetrics(
                asOf, paidIn, distributed, nav, basis, lastValuationDate, totalValue,
                dpi, rvpi, tvpi,
                irr.isPresent() ? irr.getAsDouble() : null,
                twr);
    }

    /**
     * Time-weighted return through the last valuation.
     * Each period between valuations gets a Modified Dietz return:
     *     r = (V_end - V_start - CF) / (V_start + sum(w_i * CF_i))
     * where CF is money into the fund and w_i is the fraction of the period it was invested.
     * The periods are then chained: (1 + r1)(1 + r2)... - 1.
     * The first period starts at the first cash flow with a value of zero.
     */
    static Double linkedModifiedDietz(List<FundCashFlow> flows, List<Valuation> values) {
        if (flows.isEmpty() || values.isEmpty()) {
            return null;
        }

        LocalDate start = flows.getFirst().date();
        List<Valuation> points = new ArrayList<>();
        points.add(new Valuation(start, BigDecimal.ZERO));
        values.stream().filter(v -> v.date().isAfter(start)).forEach(points::add);
        if (points.size() < 2) {
            return null;
        }

        double growth = 1.0;
        for (int k = 1; k < points.size(); k++) {
            LocalDate periodStart = points.get(k - 1).date();
            LocalDate periodEnd = points.get(k).date();
            double startValue = points.get(k - 1).nav().doubleValue();
            double endValue = points.get(k).nav().doubleValue();
            long length = ChronoUnit.DAYS.between(periodStart, periodEnd);

            double netFlow = 0;
            double weightedFlow = 0;
            for (FundCashFlow f : flows) {
                boolean afterStart = (k == 1) ? !f.date().isBefore(periodStart) : f.date().isAfter(periodStart);
                if (afterStart && !f.date().isAfter(periodEnd)) {
                    double intoFund = f.type() == FundCashFlowType.CONTRIBUTION
                            ? f.amount().doubleValue() : -f.amount().doubleValue();
                    double weight = (double) ChronoUnit.DAYS.between(f.date(), periodEnd) / length;
                    netFlow += intoFund;
                    weightedFlow += intoFund * weight;
                }
            }

            double capital = startValue + weightedFlow;
            if (capital <= 0) {
                return null;   // no meaningful capital at work in this period
            }
            growth *= 1 + (endValue - startValue - netFlow) / capital;
        }
        return growth - 1;
    }

    private static BigDecimal sum(List<FundCashFlow> flows, FundCashFlowType type) {
        return flows.stream()
                .filter(f -> f.type() == type)
                .map(FundCashFlow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}