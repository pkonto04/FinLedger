package com.pkonto.finledger.entity;

import com.pkonto.finledger.reconciliation.MatchStatus;
import com.pkonto.finledger.reconciliation.ReconciliationItem;
import com.pkonto.finledger.reconciliation.ReconciliationResult;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** One saved reconciliation: the summary plus every item, exactly as it was at the time. */
@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {

    // Breaks first (that's what someone opens the report to see), then matches
    private static final Comparator<ReconciliationItem> REPORT_ORDER = Comparator
            .comparingInt((ReconciliationItem i) -> statusRank(i.status()))
            .thenComparingInt(i -> i.statementLine() != null ? i.statementLine().lineNumber() : Integer.MAX_VALUE)
            .thenComparingLong(i -> i.ledgerEntry() != null ? i.ledgerEntry().transactionId() : Long.MAX_VALUE);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "statement_line_count", nullable = false)
    private int statementLineCount;

    @Column(name = "ledger_entry_count", nullable = false)
    private int ledgerEntryCount;

    @Column(name = "matched_count", nullable = false)
    private int matchedCount;

    @Column(name = "amount_mismatch_count", nullable = false)
    private int amountMismatchCount;

    @Column(name = "missing_in_ledger_count", nullable = false)
    private int missingInLedgerCount;

    @Column(name = "missing_in_statement_count", nullable = false)
    private int missingInStatementCount;

    @Column(name = "statement_net", nullable = false)
    private BigDecimal statementNet;

    @Column(name = "ledger_net", nullable = false)
    private BigDecimal ledgerNet;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "run", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ReconciliationRunItem> items = new ArrayList<>();

    protected ReconciliationRun() {
    }

    public ReconciliationRun(Long accountId, Long userId, LocalDate periodFrom, LocalDate periodTo,
                             String fileName, int statementLineCount, int ledgerEntryCount,
                             ReconciliationResult result) {
        this.accountId = accountId;
        this.userId = userId;
        this.periodFrom = periodFrom;
        this.periodTo = periodTo;
        this.fileName = fileName;
        this.statementLineCount = statementLineCount;
        this.ledgerEntryCount = ledgerEntryCount;
        this.matchedCount = (int) result.count(MatchStatus.MATCHED);
        this.amountMismatchCount = (int) result.count(MatchStatus.AMOUNT_MISMATCH);
        this.missingInLedgerCount = (int) result.count(MatchStatus.MISSING_IN_LEDGER);
        this.missingInStatementCount = (int) result.count(MatchStatus.MISSING_IN_STATEMENT);
        this.statementNet = result.statementNet();
        this.ledgerNet = result.ledgerNet();
        this.createdAt = LocalDateTime.now();

        result.items().stream()
                .sorted(REPORT_ORDER)
                .forEach(item -> items.add(ReconciliationRunItem.from(this, item)));
    }

    private static int statusRank(MatchStatus status) {
        return switch (status) {
            case AMOUNT_MISMATCH -> 0;
            case MISSING_IN_LEDGER -> 1;
            case MISSING_IN_STATEMENT -> 2;
            case MATCHED -> 3;
        };
    }

    public boolean isClean() {
        return amountMismatchCount + missingInLedgerCount + missingInStatementCount == 0;
    }

    public BigDecimal getNetDifference() {
        return statementNet.subtract(ledgerNet);
    }

    public Long getId() { return id; }
    public Long getAccountId() { return accountId; }
    public Long getUserId() { return userId; }
    public LocalDate getPeriodFrom() { return periodFrom; }
    public LocalDate getPeriodTo() { return periodTo; }
    public String getFileName() { return fileName; }
    public int getStatementLineCount() { return statementLineCount; }
    public int getLedgerEntryCount() { return ledgerEntryCount; }
    public int getMatchedCount() { return matchedCount; }
    public int getAmountMismatchCount() { return amountMismatchCount; }
    public int getMissingInLedgerCount() { return missingInLedgerCount; }
    public int getMissingInStatementCount() { return missingInStatementCount; }
    public BigDecimal getStatementNet() { return statementNet; }
    public BigDecimal getLedgerNet() { return ledgerNet; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public List<ReconciliationRunItem> getItems() { return items; }
}