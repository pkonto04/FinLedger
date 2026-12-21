package com.pkonto.finledger;

import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.reconciliation.*;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.pkonto.finledger.enums.TransactionType.CREDIT;
import static com.pkonto.finledger.enums.TransactionType.DEBIT;
import static org.junit.jupiter.api.Assertions.*;

class ReconciliationEngineTest {

    private final ReconciliationEngine engine = new ReconciliationEngine(2);

    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);

    private static StatementLine line(int n, LocalDate date, TransactionType type, String amount, String ref) {
        return new StatementLine(n, "CUST-" + n, date, type, new BigDecimal(amount), ref);
    }

    private static LedgerEntry entry(long id, LocalDate date, TransactionType type, String amount, UUID ref) {
        return new LedgerEntry(id, date, type, new BigDecimal(amount), ref);
    }

    private static ReconciliationItem only(ReconciliationResult result, MatchStatus status) {
        List<ReconciliationItem> found = result.items().stream().filter(i -> i.status() == status).toList();
        assertEquals(1, found.size(), "Expected exactly one " + status);
        return found.getFirst();
    }

    @Test
    void matchesByReferenceEvenWhenDatesDiffer() {
        UUID ref = UUID.randomUUID();
        var result = engine.reconcile(
                List.of(line(1, DAY_1.plusDays(10), DEBIT, "250.00", ref.toString())),
                List.of(entry(1, DAY_1, DEBIT, "250.00", ref)));

        var item = only(result, MatchStatus.MATCHED);
        assertEquals(MatchMethod.REFERENCE, item.method());
        assertTrue(result.isClean());
    }

    @Test
    void referenceMatchingIsCaseAndWhitespaceInsensitive() {
        UUID ref = UUID.randomUUID();
        var result = engine.reconcile(
                List.of(line(1, DAY_1, DEBIT, "250.00", "  " + ref.toString().toUpperCase() + " ")),
                List.of(entry(1, DAY_1, DEBIT, "250.00", ref)));

        assertTrue(result.isClean());
    }

    @Test
    void sameReferenceDifferentAmountIsAMismatch() {
        UUID ref = UUID.randomUUID();
        var result = engine.reconcile(
                List.of(line(1, DAY_1, DEBIT, "260.00", ref.toString())),
                List.of(entry(1, DAY_1, DEBIT, "250.00", ref)));

        var item = only(result, MatchStatus.AMOUNT_MISMATCH);
        assertEquals(0, item.difference().compareTo(new BigDecimal("10.00")));
        assertFalse(result.isClean());
    }

    @Test
    void matchesByAmountAndDateWithinSettlementTolerance() {
        // Booked on day 1, settled at the custodian on day 3 (T+2)
        var result = engine.reconcile(
                List.of(line(1, DAY_1.plusDays(2), CREDIT, "1000.00", null)),
                List.of(entry(1, DAY_1, CREDIT, "1000.00", null)));

        var item = only(result, MatchStatus.MATCHED);
        assertEquals(MatchMethod.AMOUNT_AND_DATE, item.method());
    }

    @Test
    void outsideToleranceIsABreakOnBothSides() {
        var result = engine.reconcile(
                List.of(line(1, DAY_1.plusDays(3), CREDIT, "1000.00", null)),
                List.of(entry(1, DAY_1, CREDIT, "1000.00", null)));

        only(result, MatchStatus.MISSING_IN_LEDGER);
        only(result, MatchStatus.MISSING_IN_STATEMENT);
    }

    @Test
    void differentAmountsAreNeverPairedWithoutAReference() {
        var result = engine.reconcile(
                List.of(line(1, DAY_1, CREDIT, "1000.01", null)),
                List.of(entry(1, DAY_1, CREDIT, "1000.00", null)));

        only(result, MatchStatus.MISSING_IN_LEDGER);
        only(result, MatchStatus.MISSING_IN_STATEMENT);
        assertEquals(0, result.count(MatchStatus.MATCHED));
    }

    @Test
    void typeMustMatch() {
        var result = engine.reconcile(
                List.of(line(1, DAY_1, DEBIT, "100.00", null)),
                List.of(entry(1, DAY_1, CREDIT, "100.00", null)));

        assertEquals(0, result.count(MatchStatus.MATCHED));
    }

    @Test
    void closestDateWinsWhenAmountsRepeat() {
        // Two identical 100 credits on day 1 and day 3; the statement has them on day 3 and day 1.
        // Each statement line must pair with its own ledger entry, not whichever comes first.
        var result = engine.reconcile(
                List.of(
                        line(1, DAY_1.plusDays(2), CREDIT, "100.00", null),
                        line(2, DAY_1, CREDIT, "100.00", null)),
                List.of(
                        entry(10, DAY_1, CREDIT, "100.00", null),
                        entry(11, DAY_1.plusDays(2), CREDIT, "100.00", null)));

        assertTrue(result.isClean());
        for (ReconciliationItem item : result.items()) {
            assertEquals(item.statementLine().valueDate(), item.ledgerEntry().date(),
                    "Each line should pair with the same-day entry");
        }
    }

    @Test
    void eachLedgerEntryIsUsedAtMostOnce() {
        // Two statement lines, one ledger entry: one matches, one is missing in the ledger
        var result = engine.reconcile(
                List.of(
                        line(1, DAY_1, CREDIT, "100.00", null),
                        line(2, DAY_1, CREDIT, "100.00", null)),
                List.of(entry(1, DAY_1, CREDIT, "100.00", null)));

        assertEquals(1, result.count(MatchStatus.MATCHED));
        var missing = only(result, MatchStatus.MISSING_IN_LEDGER);
        assertEquals(2, missing.statementLine().lineNumber());   // deterministic: earlier line wins the tie
    }

    @Test
    void mixedStatementProducesAFullReport() {
        UUID transferRef = UUID.randomUUID();

        var result = engine.reconcile(
                List.of(
                        line(1, DAY_1, CREDIT, "1000.00", null),                     // matches entry 1 by amount/date
                        line(2, DAY_1.plusDays(1), DEBIT, "300.00", transferRef.toString()), // matches entry 2 by reference
                        line(3, DAY_1.plusDays(2), DEBIT, "15.00", null)),           // bank fee FinLedger doesn't know about
                List.of(
                        entry(1, DAY_1, CREDIT, "1000.00", null),
                        entry(2, DAY_1, DEBIT, "300.00", transferRef),
                        entry(3, DAY_1.plusDays(1), DEBIT, "50.00", null)));         // not on the statement yet

        assertEquals(2, result.count(MatchStatus.MATCHED));
        assertEquals(1, result.count(MatchStatus.MISSING_IN_LEDGER));
        assertEquals(1, result.count(MatchStatus.MISSING_IN_STATEMENT));

        // Statement net: +1000 - 300 - 15 = 685. Ledger net: +1000 - 300 - 50 = 650.
        assertEquals(0, result.statementNet().compareTo(new BigDecimal("685.00")));
        assertEquals(0, result.ledgerNet().compareTo(new BigDecimal("650.00")));
        assertEquals(0, result.netDifference().compareTo(new BigDecimal("35.00")));
    }

    @Test
    void emptyStatementAndLedgerIsClean() {
        var result = engine.reconcile(List.of(), List.of());
        assertTrue(result.isClean());
        assertEquals(0, result.netDifference().signum());
    }

    @Test
    void negativeToleranceIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ReconciliationEngine(-1));
    }
}