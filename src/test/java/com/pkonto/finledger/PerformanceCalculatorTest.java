package com.pkonto.finledger;

import com.pkonto.finledger.performance.*;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.pkonto.finledger.performance.FundCashFlowType.CONTRIBUTION;
import static com.pkonto.finledger.performance.FundCashFlowType.DISTRIBUTION;
import static org.junit.jupiter.api.Assertions.*;

class PerformanceCalculatorTest {

    private final PerformanceCalculator calculator = new PerformanceCalculator();

    private static final List<FundCashFlow> FLOWS = List.of(
            new FundCashFlow(LocalDate.of(2020, 1, 15), CONTRIBUTION, new BigDecimal("1000000")),
            new FundCashFlow(LocalDate.of(2020, 7, 1), CONTRIBUTION, new BigDecimal("500000")),
            new FundCashFlow(LocalDate.of(2021, 6, 30), DISTRIBUTION, new BigDecimal("300000")),
            new FundCashFlow(LocalDate.of(2022, 3, 31), DISTRIBUTION, new BigDecimal("200000")));

    private static final List<Valuation> VALUATIONS = List.of(
            new Valuation(LocalDate.of(2021, 12, 31), new BigDecimal("1600000")),
            new Valuation(LocalDate.of(2022, 6, 30), new BigDecimal("1550000")));

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void metricsOnAValuationDate() {
        PerformanceMetrics m = calculator.calculate(FLOWS, VALUATIONS, LocalDate.of(2022, 6, 30));

        assertDecimal("1500000", m.paidIn());
        assertDecimal("500000", m.distributed());
        assertDecimal("1550000", m.nav());
        assertEquals(NavBasis.VALUATION, m.navBasis());
        assertDecimal("2050000", m.totalValue());

        assertDecimal("0.3333", m.dpi());
        assertDecimal("1.0333", m.rvpi());
        assertDecimal("1.3667", m.tvpi());

        // Reference values computed independently (bisection on the XIRR equation / chained Modified Dietz)
        assertEquals(0.1581509505, m.irr(), 1e-8);
        assertEquals(0.4370613996, m.twr(), 1e-8);
    }

    @Test
    void navIsRolledForwardForCashFlowsSinceTheLastValuation() {
        // Between valuations: last NAV 1,600,000 (31 Dec), then a 200,000 distribution (31 Mar)
        PerformanceMetrics m = calculator.calculate(FLOWS, VALUATIONS, LocalDate.of(2022, 4, 30));

        assertDecimal("1400000", m.nav());
        assertEquals(NavBasis.ROLLED_FORWARD, m.navBasis());
        assertEquals(LocalDate.of(2021, 12, 31), m.lastValuationDate());

        // Without the roll-forward TVPI would wrongly count the 200,000 twice
        assertDecimal("1.2667", m.tvpi());
        assertEquals(0.1258556956, m.irr(), 1e-8);
    }

    @Test
    void beforeAnyValuationNavFallsBackToCost() {
        PerformanceMetrics m = calculator.calculate(FLOWS, VALUATIONS, LocalDate.of(2020, 12, 31));

        assertDecimal("1500000", m.paidIn());
        assertDecimal("0", m.distributed());
        assertDecimal("1500000", m.nav());
        assertEquals(NavBasis.COST, m.navBasis());
        assertDecimal("1.0000", m.tvpi());
        assertEquals(0.0, m.irr(), 1e-9);   // valued at cost: no gain, no loss
        assertNull(m.twr());                // no valuation yet
    }

    @Test
    void tvpiIsDpiPlusRvpi() {
        PerformanceMetrics m = calculator.calculate(FLOWS, VALUATIONS, LocalDate.of(2022, 6, 30));
        BigDecimal sum = m.dpi().add(m.rvpi());
        assertTrue(sum.subtract(m.tvpi()).abs().compareTo(new BigDecimal("0.0001")) <= 0);
    }

    @Test
    void navNeverGoesNegative() {
        // A distribution after the valuation that exceeds it: the rolled-forward NAV floors at zero
        PerformanceMetrics m = calculator.calculate(
                List.of(
                        new FundCashFlow(LocalDate.of(2021, 1, 1), CONTRIBUTION, new BigDecimal("100")),
                        new FundCashFlow(LocalDate.of(2021, 9, 1), DISTRIBUTION, new BigDecimal("150"))),
                List.of(new Valuation(LocalDate.of(2021, 6, 30), new BigDecimal("120"))),
                LocalDate.of(2021, 12, 31));

        assertDecimal("0", m.nav());
        assertDecimal("1.5000", m.tvpi());   // all value has been returned as cash
        assertDecimal("1.5000", m.dpi());
    }

    @Test
    void nothingPaidInMeansNoMultiplesOrReturns() {
        PerformanceMetrics m = calculator.calculate(List.of(), List.of(), LocalDate.of(2022, 1, 1));

        assertDecimal("0", m.paidIn());
        assertNull(m.tvpi());
        assertNull(m.dpi());
        assertNull(m.rvpi());
        assertNull(m.irr());
        assertNull(m.twr());
    }
}