package com.pkonto.finledger.fees;

import com.pkonto.finledger.performance.FundCashFlow;
import com.pkonto.finledger.performance.FundCashFlowType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Management fee, accrued daily (ACT/365) and grouped into calendar quarters:
 *   during the investment period: commitment x investment-period rate / 365 per day
 *   afterwards:                   net invested capital x post-period rate / 365 per day
 * Net invested capital = paid-in - distributed (as of that day), floored at zero.
 *
 * Each quarter is rounded to cents; the total is the sum of the rounded quarters,
 * so the schedule always adds up to the total shown.
 */
public class ManagementFeeCalculator {

    private static final BigDecimal DAYS_IN_YEAR = BigDecimal.valueOf(365);

    public ManagementFeeSchedule calculate(BigDecimal commitment, FeeTerms terms,
                                           List<FundCashFlow> cashFlows, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("'to' must be on or after 'from'");
        }

        List<FeePeriod> periods = new ArrayList<>();
        LocalDate periodStart = from;

        while (!periodStart.isAfter(to)) {
            LocalDate quarterEnd = endOfQuarter(periodStart);
            LocalDate periodEnd = quarterEnd.isAfter(to) ? to : quarterEnd;

            BigDecimal accrued = BigDecimal.ZERO;
            int chargeableDays = 0;

            for (LocalDate day = periodStart; !day.isAfter(periodEnd); day = day.plusDays(1)) {
                if (day.isBefore(terms.feeStartDate())) {
                    continue;
                }
                boolean investmentPeriod = !day.isAfter(terms.investmentPeriodEnd());
                BigDecimal basis = investmentPeriod ? commitment : netInvestedCapital(cashFlows, day);
                BigDecimal rate = investmentPeriod ? terms.investmentPeriodRate() : terms.postInvestmentPeriodRate();

                accrued = accrued.add(basis.multiply(rate).divide(DAYS_IN_YEAR, 12, RoundingMode.HALF_UP));
                chargeableDays++;
            }

            periods.add(new FeePeriod(periodStart, periodEnd, chargeableDays,
                    accrued.setScale(2, RoundingMode.HALF_UP)));
            periodStart = periodEnd.plusDays(1);
        }

        BigDecimal total = periods.stream()
                .map(FeePeriod::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new ManagementFeeSchedule(from, to, List.copyOf(periods), total);
    }

    /** Paid-in minus distributed, counting cash flows on or before the day; never negative. */
    static BigDecimal netInvestedCapital(List<FundCashFlow> cashFlows, LocalDate day) {
        BigDecimal net = BigDecimal.ZERO;
        for (FundCashFlow f : cashFlows) {
            if (!f.date().isAfter(day)) {
                net = f.type() == FundCashFlowType.CONTRIBUTION ? net.add(f.amount()) : net.subtract(f.amount());
            }
        }
        return net.max(BigDecimal.ZERO);
    }

    static LocalDate endOfQuarter(LocalDate day) {
        int lastMonthOfQuarter = ((day.getMonthValue() - 1) / 3) * 3 + 3;
        return YearMonth.of(day.getYear(), lastMonthOfQuarter).atEndOfMonth();
    }
}