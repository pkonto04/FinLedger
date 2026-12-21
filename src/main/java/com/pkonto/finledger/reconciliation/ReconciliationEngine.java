package com.pkonto.finledger.reconciliation;

import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Matches an external statement against ledger entries.
 *
 * Pass 1: by reference (statement reference == ledger transferReferenceId, same type).
 * Pass 2: by type + exact amount + value date within a tolerance, closest date first.
 * Leftovers are breaks: MISSING_IN_LEDGER or MISSING_IN_STATEMENT.
 *
 * Conservative by design: pass 2 never pairs different amounts. A wrong match hides a
 * real problem; a flagged break only costs a quick manual check.
 *
 * Pure and stateless: no database, no Spring. Same input, same output, every time.
 */
public class ReconciliationEngine {

    private final int dateToleranceDays;

    public ReconciliationEngine(int dateToleranceDays) {
        if (dateToleranceDays < 0) {
            throw new IllegalArgumentException("dateToleranceDays must be 0 or greater");
        }
        this.dateToleranceDays = dateToleranceDays;
    }

    public ReconciliationResult reconcile(List<StatementLine> statement, List<LedgerEntry> ledger) {
        List<ReconciliationItem> items = new ArrayList<>();
        Set<Long> usedLedgerIds = new HashSet<>();
        List<StatementLine> unmatched = new ArrayList<>();

        // ---- Pass 1: by reference ----
        Map<String, List<LedgerEntry>> ledgerByReference = new HashMap<>();
        for (LedgerEntry entry : ledger) {
            if (entry.transferReferenceId() != null) {
                ledgerByReference
                        .computeIfAbsent(normalise(entry.transferReferenceId().toString()), k -> new ArrayList<>())
                        .add(entry);
            }
        }

        for (StatementLine line : statement) {
            LedgerEntry candidate = null;
            if (line.reference() != null && !line.reference().isBlank()) {
                candidate = ledgerByReference
                        .getOrDefault(normalise(line.reference()), List.of())
                        .stream()
                        .filter(e -> e.type() == line.type() && !usedLedgerIds.contains(e.transactionId()))
                        .findFirst()
                        .orElse(null);
            }

            if (candidate == null) {
                unmatched.add(line);
                continue;
            }

            usedLedgerIds.add(candidate.transactionId());
            BigDecimal difference = line.amount().subtract(candidate.amount());
            MatchStatus status = difference.signum() == 0 ? MatchStatus.MATCHED : MatchStatus.AMOUNT_MISMATCH;
            items.add(new ReconciliationItem(status, MatchMethod.REFERENCE, line, candidate, difference));
        }

        // ---- Pass 2: by type + amount + date window ----
        // Build every acceptable pair, then assign greedily from the closest dates outward.
        // Sorting globally (not line by line) stops an early line "stealing" another line's better match.
        record Candidate(StatementLine line, LedgerEntry entry, long dayDistance) {}

        List<Candidate> candidates = new ArrayList<>();
        for (StatementLine line : unmatched) {
            for (LedgerEntry entry : ledger) {
                if (usedLedgerIds.contains(entry.transactionId())) continue;
                if (entry.type() != line.type()) continue;
                if (entry.amount().compareTo(line.amount()) != 0) continue;

                long distance = Math.abs(ChronoUnit.DAYS.between(entry.date(), line.valueDate()));
                if (distance <= dateToleranceDays) {
                    candidates.add(new Candidate(line, entry, distance));
                }
            }
        }

        candidates.sort(Comparator
                .comparingLong(Candidate::dayDistance)
                .thenComparingInt(c -> c.line().lineNumber())
                .thenComparingLong(c -> c.entry().transactionId()));

        Set<Integer> matchedLines = new HashSet<>();
        for (Candidate c : candidates) {
            if (matchedLines.contains(c.line().lineNumber())) continue;
            if (usedLedgerIds.contains(c.entry().transactionId())) continue;

            matchedLines.add(c.line().lineNumber());
            usedLedgerIds.add(c.entry().transactionId());
            items.add(new ReconciliationItem(
                    MatchStatus.MATCHED, MatchMethod.AMOUNT_AND_DATE, c.line(), c.entry(), BigDecimal.ZERO));
        }

        // ---- Leftovers are breaks ----
        for (StatementLine line : unmatched) {
            if (!matchedLines.contains(line.lineNumber())) {
                items.add(new ReconciliationItem(
                        MatchStatus.MISSING_IN_LEDGER, MatchMethod.NONE, line, null, line.amount()));
            }
        }

        for (LedgerEntry entry : ledger) {
            if (!usedLedgerIds.contains(entry.transactionId())) {
                items.add(new ReconciliationItem(
                        MatchStatus.MISSING_IN_STATEMENT, MatchMethod.NONE, null, entry, entry.amount().negate()));
            }
        }

        BigDecimal statementNet = statement.stream()
                .map(l -> ReconciliationResult.signed(l.type(), l.amount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal ledgerNet = ledger.stream()
                .map(e -> ReconciliationResult.signed(e.type(), e.amount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new ReconciliationResult(List.copyOf(items), statementNet, ledgerNet);
    }

    private static String normalise(String reference) {
        return reference.trim().toLowerCase(Locale.ROOT);
    }
}