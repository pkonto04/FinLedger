package com.pkonto.finledger.entity;

import com.pkonto.finledger.performance.Valuation;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "investment_valuations")
public class InvestmentValuation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "investment_id", nullable = false)
    private Long investmentId;

    @Column(name = "valuation_date", nullable = false)
    private LocalDate valuationDate;

    @Column(nullable = false)
    private BigDecimal nav;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected InvestmentValuation() {
    }

    public InvestmentValuation(Long investmentId, LocalDate valuationDate, BigDecimal nav) {
        this.investmentId = investmentId;
        this.valuationDate = valuationDate;
        this.nav = nav;
        this.createdAt = LocalDateTime.now();
    }

    /** The calculator's view of this row. */
    public Valuation toValuation() {
        return new Valuation(valuationDate, nav);
    }

    public Long getId() { return id; }
    public Long getInvestmentId() { return investmentId; }
    public LocalDate getValuationDate() { return valuationDate; }
    public BigDecimal getNav() { return nav; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}