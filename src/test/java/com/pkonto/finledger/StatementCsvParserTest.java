package com.pkonto.finledger;

import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.reconciliation.StatementCsvParser;
import com.pkonto.finledger.reconciliation.StatementLine;
import com.pkonto.finledger.reconciliation.StatementParseException;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StatementCsvParserTest {

    private final StatementCsvParser parser = new StatementCsvParser();

    private List<StatementLine> parse(String csv) {
        return parser.parse(new StringReader(csv));
    }

    private List<String> errorsFor(StatementCsvParser p, String csv) {
        StatementParseException e = assertThrows(StatementParseException.class,
                () -> p.parse(new StringReader(csv)));
        return e.errors();
    }

    private List<String> errorsFor(String csv) {
        return errorsFor(parser, csv);
    }

    private static void assertHasError(List<String> errors, String fragment) {
        assertTrue(errors.stream().anyMatch(e -> e.contains(fragment)),
                () -> "Expected an error containing \"" + fragment + "\" but got " + errors);
    }

    @Test
    void parsesAValidStatement() {
        List<StatementLine> lines = parse("""
                external_id,value_date,type,amount,reference
                CUST-001,2026-12-01,CREDIT,1000.00,
                CUST-002,2026-12-02,debit,250.5,7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77
                """);

        assertEquals(2, lines.size());

        StatementLine first = lines.get(0);
        assertEquals(2, first.lineNumber());
        assertEquals("CUST-001", first.externalId());
        assertEquals(LocalDate.of(2026, 12, 1), first.valueDate());
        assertEquals(TransactionType.CREDIT, first.type());
        assertEquals(0, first.amount().compareTo(new BigDecimal("1000.00")));
        assertNull(first.reference());

        StatementLine second = lines.get(1);
        assertEquals(TransactionType.DEBIT, second.type());   // lower case accepted
        assertEquals(0, second.amount().compareTo(new BigDecimal("250.50")));
        assertEquals("7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77", second.reference());
    }

    @Test
    void headerIsCaseInsensitiveInAnyOrderAndReferenceIsOptional() {
        List<StatementLine> lines = parse("""
                Amount,TYPE, value_date ,External_ID
                100.00,CREDIT,2026-12-01,X-1
                """);

        assertEquals(1, lines.size());
        assertEquals("X-1", lines.getFirst().externalId());
        assertNull(lines.getFirst().reference());
    }

    @Test
    void excelByteOrderMarkIsIgnored() {
        List<StatementLine> lines = parse(
                "\uFEFFexternal_id,value_date,type,amount\nX-1,2026-12-01,CREDIT,1.00\n");

        assertEquals(1, lines.size());
    }

    @Test
    void quotedFieldsMayContainCommasAndQuotes() {
        List<StatementLine> lines = parse(
                "external_id,value_date,type,amount\n"
                        + "\"ACME, Inc \"\"fee\"\"\",2026-12-01,DEBIT,15.00\n");

        assertEquals("ACME, Inc \"fee\"", lines.getFirst().externalId());
    }

    @Test
    void blankLinesAreSkippedAndLineNumbersStayPhysical() {
        List<StatementLine> lines = parse("""
                external_id,value_date,type,amount

                X-1,2026-12-01,CREDIT,1.00
                """);

        assertEquals(1, lines.size());
        assertEquals(3, lines.getFirst().lineNumber());
    }

    @Test
    void headerOnlyIsAValidEmptyStatement() {
        assertTrue(parse("external_id,value_date,type,amount\n").isEmpty());
    }

    @Test
    void everyRowErrorIsReportedWithItsLineNumber() {
        List<String> errors = errorsFor("""
                external_id,value_date,type,amount
                ,2026-12-01,CREDIT,10.00
                A,2026-13-01,CREDIT,10.00
                B,2026-12-01,REFUND,10.00
                C,2026-12-01,CREDIT,abc
                D,2026-12-01,CREDIT,-5.00
                E,2026-12-01,CREDIT,1.005
                F,2026-12-01,CREDIT,1,000.00
                """);

        assertHasError(errors, "line 2: external_id is required");
        assertHasError(errors, "line 3: value_date '2026-13-01' is not a valid date");
        assertHasError(errors, "line 4: type 'REFUND' must be CREDIT or DEBIT");
        assertHasError(errors, "line 5: amount 'abc' is not a number");
        assertHasError(errors, "line 6: amount must be greater than 0");
        assertHasError(errors, "line 7: amount has more than 2 decimal places");
        assertHasError(errors, "line 8: expected 4 columns but found 5");   // the comma in 1,000.00
        assertEquals(7, errors.size());
    }

    @Test
    void duplicateExternalIdsAreRejected() {
        List<String> errors = errorsFor("""
                external_id,value_date,type,amount
                X-1,2026-12-01,CREDIT,1.00
                X-1,2026-12-02,CREDIT,2.00
                """);

        assertHasError(errors, "line 3: external_id 'X-1' appears more than once (first on line 2)");
    }

    @Test
    void unclosedQuoteIsRejected() {
        List<String> errors = errorsFor("""
                external_id,value_date,type,amount
                "X-1,2026-12-01,CREDIT,1.00
                """);

        assertHasError(errors, "line 2: unclosed quote");
    }

    @Test
    void missingOrDuplicateColumnsAreRejected() {
        assertHasError(errorsFor("external_id,value_date,type\n"),
                "line 1: missing required column 'amount'");

        assertHasError(errorsFor("external_id,value_date,type,amount,type\n"),
                "line 1: duplicate column 'type'");
    }

    @Test
    void emptyFileIsRejected() {
        assertHasError(errorsFor(""), "Statement is empty");
    }

    @Test
    void rowLimitIsEnforced() {
        List<String> errors = errorsFor(new StatementCsvParser(2), """
                external_id,value_date,type,amount
                X-1,2026-12-01,CREDIT,1.00
                X-2,2026-12-01,CREDIT,1.00
                X-3,2026-12-01,CREDIT,1.00
                """);

        assertHasError(errors, "more than 2 rows");
    }
}