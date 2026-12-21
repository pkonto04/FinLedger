package com.pkonto.finledger.entity;

import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.reconciliation.LedgerEntry;
import com.pkonto.finledger.reconciliation.MatchMethod;
import com.pkonto.finledger.reconciliation.MatchStatus;
import com.pkonto.finledger.reconciliation.ReconciliationItem;
import com.pkonto.finledger.reconciliation.StatementLine;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One row of a saved reconciliation report. Copies the compared values (not just ids),
 * so the report still says exactly what was compared even if the ledger changes later.
 */
@Entity
@Table(name = "reconciliation_items")
public class ReconciliationRunItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id", nullable = false)
    private ReconciliationRun run;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MatchStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MatchMethod method;

    @Column(name = "statement_line_number")
    private Integer statementLineNumber;

    @Column(name = "statement_external_id")
    private String statementExternalId;

    @Column(name = "statement_value_date")
    private LocalDate statementValueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "statement_type", length = 10)
    private TransactionType statementType;

    @Column(name = "statement_amount")
    private BigDecimal statementAmount;

    @Column(name = "statement_reference")
    private String statementReference;

    @Column(name = "ledger_transaction_id")
    private Long ledgerTransactionId;

    @Column(name = "ledger_date")
    private LocalDate ledgerDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "ledger_type", length = 10)
    private TransactionType ledgerType;

    @Column(name = "ledger_amount")
    private BigDecimal ledgerAmount;

    @Column(nullable = false)
    private BigDecimal difference;

    protected ReconciliationRunItem() {
    }

    static ReconciliationRunItem from(ReconciliationRun run, ReconciliationItem item) {
        ReconciliationRunItem row = new ReconciliationRunItem();
        row.run = run;
        row.status = item.status();
        row.method = item.method();
        row.difference = item.difference();

        StatementLine line = item.statementLine();
        if (line != null) {
            row.statementLineNumber = line.lineNumber();
            row.statementExternalId = line.externalId();
            row.statementValueDate = line.valueDate();
            row.statementType = line.type();
            row.statementAmount = line.amount();
            row.statementReference = line.reference();
        }

        LedgerEntry entry = item.ledgerEntry();
        if (entry != null) {
            row.ledgerTransactionId = entry.transactionId();
            row.ledgerDate = entry.date();
            row.ledgerType = entry.type();
            row.ledgerAmount = entry.amount();
        }
        return row;
    }

    public Long getId() { return id; }
    public MatchStatus getStatus() { return status; }
    public MatchMethod getMethod() { return method; }
    public Integer getStatementLineNumber() { return statementLineNumber; }
    public String getStatementExternalId() { return statementExternalId; }
    public LocalDate getStatementValueDate() { return statementValueDate; }
    public TransactionType getStatementType() { return statementType; }
    public BigDecimal getStatementAmount() { return statementAmount; }
    public String getStatementReference() { return statementReference; }
    public Long getLedgerTransactionId() { return ledgerTransactionId; }
    public LocalDate getLedgerDate() { return ledgerDate; }
    public TransactionType getLedgerType() { return ledgerType; }
    public BigDecimal getLedgerAmount() { return ledgerAmount; }
    public BigDecimal getDifference() { return difference; }
}