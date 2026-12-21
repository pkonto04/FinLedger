package com.pkonto.finledger.reconciliation;

import com.pkonto.finledger.enums.TransactionType;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Parses a custodian statement CSV into StatementLines.
 *
 * Strict on purpose: it rejects anything it would otherwise have to guess at,
 * and reports every problem (with line numbers) in one go.
 */
public class StatementCsvParser {

    public static final int DEFAULT_MAX_ROWS = 10_000;
    private static final int MAX_REPORTED_ERRORS = 50;

    private static final List<String> REQUIRED_COLUMNS =
            List.of("external_id", "value_date", "type", "amount");

    // Plain decimal only: no thousands separators, no exponents
    private static final Pattern PLAIN_NUMBER = Pattern.compile("^-?\\d+(\\.\\d+)?$");

    private final int maxRows;

    public StatementCsvParser() {
        this(DEFAULT_MAX_ROWS);
    }

    public StatementCsvParser(int maxRows) {
        this.maxRows = maxRows;
    }

    public List<StatementLine> parse(Reader input) {
        List<String> errors = new ArrayList<>();
        List<StatementLine> lines = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(input)) {

            // ---- Header ----
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) {
                throw new StatementParseException(List.of("Statement is empty: expected a header row"));
            }

            Map<String, Integer> columns = readHeader(stripBom(headerLine));

            // ---- Rows ----
            Map<String, Integer> firstLineOfExternalId = new HashMap<>();
            int lineNumber = 1;
            int dataRows = 0;
            String raw;

            while ((raw = reader.readLine()) != null) {
                lineNumber++;
                if (raw.isBlank()) {
                    continue;
                }

                dataRows++;
                if (dataRows > maxRows) {
                    errors.add("Statement has more than " + maxRows + " rows");
                    break;
                }

                StatementLine line = parseRow(raw, lineNumber, columns, firstLineOfExternalId, errors);
                if (line != null) {
                    lines.add(line);
                }

                if (errors.size() >= MAX_REPORTED_ERRORS) {
                    errors.add("Too many errors: stopped after " + MAX_REPORTED_ERRORS);
                    break;
                }
            }

        } catch (IOException e) {
            throw new UncheckedIOException("Could not read statement", e);
        }

        if (!errors.isEmpty()) {
            throw new StatementParseException(errors);
        }
        return List.copyOf(lines);
    }

    // ---------- header ----------

    private static Map<String, Integer> readHeader(String headerLine) {
        List<String> names;
        try {
            names = splitCsv(headerLine);
        } catch (IllegalArgumentException e) {
            throw new StatementParseException(List.of("line 1: " + e.getMessage()));
        }

        List<String> errors = new ArrayList<>();
        Map<String, Integer> columns = new HashMap<>();

        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i).toLowerCase(Locale.ROOT);
            if (columns.putIfAbsent(name, i) != null) {
                errors.add("line 1: duplicate column '" + name + "'");
            }
        }

        for (String required : REQUIRED_COLUMNS) {
            if (!columns.containsKey(required)) {
                errors.add("line 1: missing required column '" + required + "'");
            }
        }

        if (!errors.isEmpty()) {
            throw new StatementParseException(errors);
        }

        // Remember how many columns every row must have
        columns.put("__count", names.size());
        return columns;
    }

    // ---------- rows ----------

    private static StatementLine parseRow(String raw, int lineNumber, Map<String, Integer> columns,
                                          Map<String, Integer> firstLineOfExternalId, List<String> errors) {
        String at = "line " + lineNumber + ": ";

        List<String> fields;
        try {
            fields = splitCsv(raw);
        } catch (IllegalArgumentException e) {
            errors.add(at + e.getMessage());
            return null;
        }

        int expected = columns.get("__count");
        if (fields.size() != expected) {
            errors.add(at + "expected " + expected + " columns but found " + fields.size());
            return null;
        }

        int errorsBefore = errors.size();

        // external_id
        String externalId = fields.get(columns.get("external_id"));
        if (externalId.isBlank()) {
            errors.add(at + "external_id is required");
        } else {
            Integer firstLine = firstLineOfExternalId.putIfAbsent(externalId, lineNumber);
            if (firstLine != null) {
                errors.add(at + "external_id " + quote(externalId)
                        + " appears more than once (first on line " + firstLine + ")");
            }
        }

        // value_date
        String dateText = fields.get(columns.get("value_date"));
        LocalDate valueDate = null;
        try {
            valueDate = LocalDate.parse(dateText);
        } catch (DateTimeParseException e) {
            errors.add(at + "value_date " + quote(dateText) + " is not a valid date (expected YYYY-MM-DD)");
        }

        // type
        String typeText = fields.get(columns.get("type"));
        TransactionType type = null;
        try {
            type = TransactionType.valueOf(typeText.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            errors.add(at + "type " + quote(typeText) + " must be CREDIT or DEBIT");
        }

        // amount
        String amountText = fields.get(columns.get("amount"));
        BigDecimal amount = null;
        if (!PLAIN_NUMBER.matcher(amountText).matches()) {
            errors.add(at + "amount " + quote(amountText) + " is not a number");
        } else {
            amount = new BigDecimal(amountText);
            if (amount.signum() <= 0) {
                errors.add(at + "amount must be greater than 0");
            } else if (amount.stripTrailingZeros().scale() > 2) {
                errors.add(at + "amount has more than 2 decimal places");
            }
        }

        // reference (optional column, optional value)
        String reference = null;
        Integer referenceIndex = columns.get("reference");
        if (referenceIndex != null && !fields.get(referenceIndex).isBlank()) {
            reference = fields.get(referenceIndex);
        }

        if (errors.size() > errorsBefore) {
            return null;
        }
        return new StatementLine(lineNumber, externalId, valueDate, type, amount, reference);
    }

    // ---------- CSV helpers ----------

    /** Splits one CSV line. Supports "quoted, fields" and "" as an escaped quote. */
    private static List<String> splitCsv(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');   // "" inside quotes = one literal quote
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                fields.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }

        if (inQuotes) {
            throw new IllegalArgumentException("unclosed quote");
        }
        fields.add(current.toString().trim());
        return fields;
    }

    // Excel's "CSV UTF-8" adds an invisible byte-order mark before the first header
    private static String stripBom(String line) {
        return line.startsWith("\uFEFF") ? line.substring(1) : line;
    }

    // Keep echoed values short in error messages
    private static String quote(String value) {
        String shortened = value.length() > 40 ? value.substring(0, 40) + "…" : value;
        return "'" + shortened + "'";
    }
}