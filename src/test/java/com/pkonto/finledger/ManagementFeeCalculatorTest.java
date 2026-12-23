package com.pkonto.finledger;

import com.pkonto.finledger.fees.FeePeriod;
import com.pkonto.finledger.fees.FeeTerms;
import com.pkonto.finledger.fees.ManagementFeeCalculator;
import com.pkonto.finledger.fees.ManagementFeeSchedule;
import com.pkonto.finledger.performance.FundCashFlow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.pkonto.finledger.performance.FundCashFlowType.CONTRIBUTION;
import static com.pkonto.finledger.performance.FundCashFlowType.DISTRIBUTION;
import static org.junit.jupiter.api.Assertions.*;

class ManagementFeeCalculatorTest {

    private final ManagementFeeCalculator calculator = new ManagementFeeCalculator();

    private static final BigDecimal COMMITMENT = new BigDecimal("10000000");

    static final FeeTerms TERMS = new FeeTerms(
            LocalDate.of(2020, 1, 1),
            LocalDate.of(2023, 12, 31),
            new BigDecimal("0.02"),
            new BigDecimal("0.015"),
            new BigDecimal("0.08"),
            new BigDecimal("0.20"),
            new BigDecimal("1.00"));

    private static final List<FundCashFlow> FLOWS = List.of(
            new FundCashFlow(LocalDate.of(2020, 1, 1), CONTRIBUTION, new BigDecimal("4000000")),
            new FundCashFlow(LocalDate.of(2021, 7, 1), CONTRIBUTION, new BigDecimal("4000000")),
            new FundCashFlow(LocalDate.of(2024, 6, 30), DISTRIBUTION, new BigDecimal("3000000")));

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void quarterlyScheduleAcrossTheEndOfTheInvestmentPeriod() {
        ManagementFeeSchedule schedule = calculator.calculate(
                COMMITMENT, TERMS, FLOWS, LocalDate.of(2023, 10, 1), LocalDate.of(2024, 12, 31));

        List<FeePeriod> q = schedule.periods();
        assertEquals(5, q.size());

        // Q4 2023: last quarter of the investment period, 2% on the full 10m commitment
        assertEquals(92, q.get(0).chargeableDays());
        assertDecimal("50410.96", q.get(0).amount());

        // Q1 2024: 1.5% on 8m net invested (91 days: leap year)
        assertEquals(91, q.get(1).chargeableDays());
        assertDecimal("29917.81", q.get(1).amount());

        // Q2 2024: 8m for 90 days, then 5m from the 30 June distribution
        assertDecimal("29794.52", q.get(2).amount());

        // Q3 and Q4 2024: 1.5% on 5m
        assertDecimal("18904.11", q.get(3).amount());
        assertDecimal("18904.11", q.get(4).amount());

        assertDecimal("147931.51", schedule.total());
    }

    @Test
    void totalIsTheSumOfTheRoundedQuarters() {
        ManagementFeeSchedule schedule = calculator.calculate(
                COMMITMENT, TERMS, FLOWS, LocalDate.of(2020, 1, 1), LocalDate.of(2024, 12, 31));

        BigDecimal sum = schedule.periods().stream()
                .map(FeePeriod::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, sum.compareTo(schedule.total()));
        assertEquals(20, schedule.periods().size());   // 5 years of quarters
    }

    @Test
    void partialPeriodsArePorRatedByDay() {
        ManagementFeeSchedule schedule = calculator.calculate(
                COMMITMENT, TERMS, FLOWS, LocalDate.of(2023, 11, 15), LocalDate.of(2023, 12, 31));

        assertEquals(1, schedule.periods().size());
        assertEquals(47, schedule.periods().getFirst().chargeableDays());
        assertDecimal("25753.42", schedule.total());
    }

    @Test
    void nothingAccruesBeforeTheFeeStartDate() {
        ManagementFeeSchedule schedule = calculator.calculate(
                COMMITMENT, TERMS, FLOWS, LocalDate.of(2019, 12, 1), LocalDate.of(2020, 1, 31));

        assertEquals(2, schedule.periods().size());
        assertEquals(0, schedule.periods().get(0).chargeableDays());   // December 2019
        assertDecimal("0.00", schedule.periods().get(0).amount());
        assertDecimal("16986.30", schedule.total());                  // January 2020 only
    }

    @Test
    void investmentPeriodFeeIsChargedOnCommitmentEvenBeforeAnythingIsCalled() {
        ManagementFeeSchedule schedule = calculator.calculate(
                COMMITMENT, TERMS, List.of(), LocalDate.of(2023, 10, 1), LocalDate.of(2023, 12, 31));

        assertDecimal("50410.96", schedule.total());
    }

    @Test
    void netInvestedCapitalNeverGoesNegative() {
        List<FundCashFlow> flows = List.of(
                new FundCashFlow(LocalDate.of(2020, 1, 1), CONTRIBUTION, new BigDecimal("1000000")),
                new FundCashFlow(LocalDate.of(2023, 6, 30), DISTRIBUTION, new BigDecimal("2500000")));

        ManagementFeeSchedule schedule = calculator.calculate(
                COMMITMENT, TERMS, flows, LocalDate.of(2024, 1, 1), LocalDate.of(2024, 3, 31));

        assertDecimal("0.00", schedule.total());
    }

    @Test
    void invalidRangesAndTermsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(
                COMMITMENT, TERMS, FLOWS, LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1)));

        assertThrows(IllegalArgumentException.class, () -> new FeeTerms(
                LocalDate.of(2020, 1, 1), LocalDate.of(2019, 12, 31),
                new BigDecimal("0.02"), new BigDecimal("0.015"),
                new BigDecimal("0.08"), new BigDecimal("0.20"), new BigDecimal("1.00")));

        assertThrows(IllegalArgumentException.class, () -> new FeeTerms(
                LocalDate.of(2020, 1, 1), LocalDate.of(2023, 12, 31),
                new BigDecimal("2"), new BigDecimal("0.015"),   // 200% is not a fee rate
                new BigDecimal("0.08"), new BigDecimal("0.20"), new BigDecimal("1.00")));
    }
}