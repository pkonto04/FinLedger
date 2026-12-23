package com.pkonto.finledger;

import com.pkonto.finledger.fees.FeeTerms;
import com.pkonto.finledger.fees.WaterfallCalculator;
import com.pkonto.finledger.fees.WaterfallResult;
import com.pkonto.finledger.fees.WaterfallTier;
import com.pkonto.finledger.fees.WaterfallTierType;
import com.pkonto.finledger.performance.FundCashFlow;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.pkonto.finledger.performance.FundCashFlowType.CONTRIBUTION;
import static org.junit.jupiter.api.Assertions.*;

class WaterfallCalculatorTest {

    private final WaterfallCalculator calculator = new WaterfallCalculator();

    private static final LocalDate AS_OF = LocalDate.of(2025, 1, 1);

    private static final List<FundCashFlow> FLOWS = List.of(
            new FundCashFlow(LocalDate.of(2020, 1, 1), CONTRIBUTION, new BigDecimal("1000000")));

    private static final FeeTerms FULL_CATCH_UP = ManagementFeeCalculatorTest.TERMS;   // 8% / 20% / 100%

    private static final FeeTerms NO_CATCH_UP = new FeeTerms(
            LocalDate.of(2020, 1, 1), LocalDate.of(2023, 12, 31),
            new BigDecimal("0.02"), new BigDecimal("0.015"),
            new BigDecimal("0.08"), new BigDecimal("0.20"), BigDecimal.ZERO);

    private WaterfallResult run(String distributable, FeeTerms terms) {
        return calculator.calculate(FLOWS, new BigDecimal(distributable), AS_OF, terms);
    }

    private static WaterfallTier tier(WaterfallResult r, WaterfallTierType type) {
        return r.tiers().stream().filter(t -> t.tier() == type).findFirst().orElseThrow();
    }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                () -> "expected " + expected + " but was " + actual);
    }

    @Test
    void preferredReturnCompoundsAtTheHurdle() {
        assertDecimal("469947.83", run("2000000", FULL_CATCH_UP).preferredReturn());
    }

    @Test
    void withFullCatchUpTheGpEndsWithExactlyItsCarryShareOfProfit() {
        WaterfallResult r = run("2000000", FULL_CATCH_UP);

        assertDecimal("1000000", tier(r, WaterfallTierType.RETURN_OF_CAPITAL).lpAmount());
        assertDecimal("469947.83", tier(r, WaterfallTierType.PREFERRED_RETURN).lpAmount());
        assertDecimal("117486.96", tier(r, WaterfallTierType.GP_CATCH_UP).gpAmount());   // pref / 4
        assertDecimal("330052.17", tier(r, WaterfallTierType.CARRIED_INTEREST_SPLIT).lpAmount());
        assertDecimal("82513.04", tier(r, WaterfallTierType.CARRIED_INTEREST_SPLIT).gpAmount());

        // 1m profit: GP gets exactly 20% of it, the hurdle only changed WHEN the GP started sharing
        assertDecimal("1000000", r.profit());
        assertDecimal("200000.00", r.gpCarry());
        assertDecimal("1800000.00", r.lpTotal());
        assertDecimal("0.2000", r.effectiveCarryRate());
    }

    @Test
    void belowTheHurdleTheGpGetsNothing() {
        WaterfallResult r = run("1400000", FULL_CATCH_UP);

        assertDecimal("400000", tier(r, WaterfallTierType.PREFERRED_RETURN).lpAmount());
        assertDecimal("0", r.gpCarry());
        assertDecimal("0.0000", r.effectiveCarryRate());
    }

    @Test
    void partWayThroughTheCatchUpTheGpGetsEverythingAboveTheHurdle() {
        // 1,500,000 - 1,000,000 capital - 469,947.83 pref = 30,052.17, all in the catch-up tier
        WaterfallResult r = run("1500000", FULL_CATCH_UP);

        assertDecimal("30052.17", r.gpCarry());
        assertDecimal("1469947.83", r.lpTotal());
        assertDecimal("0.0601", r.effectiveCarryRate());   // still below 20%: catch-up not finished
    }

    @Test
    void aLossOnlyReturnsCapital() {
        WaterfallResult r = run("900000", FULL_CATCH_UP);

        assertDecimal("900000", tier(r, WaterfallTierType.RETURN_OF_CAPITAL).lpAmount());
        assertDecimal("0", r.gpCarry());
        assertDecimal("-100000", r.profit());
        assertNull(r.effectiveCarryRate());
    }

    @Test
    void withoutACatchUpTheGpOnlySharesProfitAboveTheHurdle() {
        WaterfallResult r = run("2000000", NO_CATCH_UP);

        // After capital and pref, 530,052.17 is left; the GP gets 20% of that
        assertDecimal("0", tier(r, WaterfallTierType.GP_CATCH_UP).total());
        assertDecimal("106010.43", r.gpCarry());
        assertDecimal("1893989.57", r.lpTotal());
    }

    @Test
    void everyCentIsAllocated() {
        for (String amount : List.of("0", "500000", "1234567.89", "1500000", "2000000", "9876543.21")) {
            WaterfallResult r = run(amount, FULL_CATCH_UP);
            BigDecimal tiers = r.tiers().stream().map(WaterfallTier::total)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            assertEquals(0, tiers.compareTo(r.distributable()), "tiers for " + amount);
            assertEquals(0, r.lpTotal().add(r.gpCarry()).compareTo(r.distributable()), "totals for " + amount);
        }
    }

    @Test
    void catchUpRateMustExceedCarryRate() {
        assertThrows(IllegalArgumentException.class, () -> new FeeTerms(
                LocalDate.of(2020, 1, 1), LocalDate.of(2023, 12, 31),
                new BigDecimal("0.02"), new BigDecimal("0.015"),
                new BigDecimal("0.08"), new BigDecimal("0.20"), new BigDecimal("0.10")));
    }
}