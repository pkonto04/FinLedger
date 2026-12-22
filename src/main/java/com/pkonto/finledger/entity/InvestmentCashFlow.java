package com.pkonto.finledger.entity;

import com.pkonto.finledger.performance.FundCashFlow;
import com.pkonto.finledger.performance.FundCashFlowType;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "investment_cash_flows")
public class InvestmentCashFlow {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "investment_id", nullable = false)
    private Long investmentId;

    @Column(name = "flow_date", nullable = false)
    private LocalDate flowDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FundCashFlowType type;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(length = 100)
    private String reference;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected InvestmentCashFlow() {
    }

    public InvestmentCashFlow(Long investmentId, LocalDate flowDate, FundCashFlowType type,
                              BigDecimal amount, String reference) {
        this.investmentId = investmentId;
        this.flowDate = flowDate;
        this.type = type;
        this.amount = amount;
        this.reference = reference;
        this.createdAt = LocalDateTime.now();
    }

    /** The calculator's view of this row. */
    public FundCashFlow toFundCashFlow() {
        return new FundCashFlow(flowDate, type, amount);
    }

    public Long getId() { return id; }
    public Long getInvestmentId() { return investmentId; }
    public LocalDate getFlowDate() { return flowDate; }
    public FundCashFlowType getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public String getReference() { return reference; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}