package com.pkonto.finledger;

import com.pkonto.finledger.performance.CashFlow;
import com.pkonto.finledger.performance.Xirr;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class XirrTest {

    private static CashFlow flow(int y, int m, int d, String amount) {
        return new CashFlow(LocalDate.of(y, m, d), new BigDecimal(amount));
    }

    // The example from Microsoft's XIRR documentation; Excel returns 0.373362535 (37.34%)
    private static List<CashFlow> excelExample() {
        return List.of(
                flow(2008, 1, 1, "-10000"),
                flow(2008, 3, 1, "2750"),
                flow(2008, 10, 30, "4250"),
                flow(2009, 2, 15, "3250"),
                flow(2009, 4, 1, "2750"));
    }

    @Test
    void matchesExcelDocumentationExample() {
        double irr = Xirr.calculate(excelExample()).orElseThrow();
        assertEquals(0.373362535, irr, 1e-8);
    }

    @Test
    void orderOfFlowsDoesNotMatter() {
        List<CashFlow> shuffled = new ArrayList<>(excelExample());
        Collections.reverse(shuffled);
        assertEquals(0.373362535, Xirr.calculate(shuffled).orElseThrow(), 1e-8);
    }

    @Test
    void usesExcels365DayYearEvenAcrossALeapYear() {
        // 366 days in 2020, but Excel still divides by 365: r = 1.1^(365/366) - 1
        double irr = Xirr.calculate(List.of(
                flow(2020, 1, 1, "-100"),
                flow(2021, 1, 1, "110"))).orElseThrow();

        assertEquals(Math.pow(1.1, 365.0 / 366.0) - 1, irr, 1e-10);
        assertEquals(0.0997135859, irr, 1e-9);
    }

    @Test
    void handlesLossesAndVeryHighReturns() {
        assertEquals(-0.2, Xirr.calculate(List.of(
                flow(2021, 1, 1, "-100"),
                flow(2022, 1, 1, "80"))).orElseThrow(), 1e-9);

        assertEquals(9.0, Xirr.calculate(List.of(
                flow(2021, 1, 1, "-100"),
                flow(2022, 1, 1, "1000"))).orElseThrow(), 1e-7);
    }

    @Test
    void isUndefinedWithoutMoneyInAndMoneyOut() {
        assertTrue(Xirr.calculate(List.of(flow(2021, 1, 1, "-100"))).isEmpty());
        assertTrue(Xirr.calculate(List.of(
                flow(2021, 1, 1, "-100"),
                flow(2022, 1, 1, "-50"))).isEmpty());
        assertTrue(Xirr.calculate(List.of()).isEmpty());
    }
}