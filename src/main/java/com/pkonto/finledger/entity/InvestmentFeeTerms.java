package com.pkonto.finledger.entity;

import com.pkonto.finledger.fees.FeeTerms;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** The fee terms of one investment. The primary key is the investment id: at most one row each. */
@Entity
@Table(name = "investment_fee_terms")
public class InvestmentFeeTerms {

    @Id
    @Column(name = "investment_id")
    private Long investmentId;

    @Column(name = "fee_start_date", nullable = false)
    private LocalDate feeStartDate;

    @Column(name = "investment_period_end", nullable = false)
    private LocalDate investmentPeriodEnd;

    @Column(name = "investment_period_rate", nullable = false)
    private BigDecimal investmentPeriodRate;

    @Column(name = "post_investment_period_rate", nullable = false)
    private BigDecimal postInvestmentPeriodRate;

    @Column(name = "hurdle_rate", nullable = false)
    private BigDecimal hurdleRate;

    @Column(name = "carry_rate", nullable = false)
    private BigDecimal carryRate;

    @Column(name = "catch_up_rate", nullable = false)
    private BigDecimal catchUpRate;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected InvestmentFeeTerms() {
    }

    public InvestmentFeeTerms(Long investmentId) {
        this.investmentId = investmentId;
    }

    public void update(FeeTerms terms) {
        this.feeStartDate = terms.feeStartDate();
        this.investmentPeriodEnd = terms.investmentPeriodEnd();
        this.investmentPeriodRate = terms.investmentPeriodRate();
        this.postInvestmentPeriodRate = terms.postInvestmentPeriodRate();
        this.hurdleRate = terms.hurdleRate();
        this.carryRate = terms.carryRate();
        this.catchUpRate = terms.catchUpRate();
        this.updatedAt = LocalDateTime.now();
    }

    /** The calculators' view of this row. */
    public FeeTerms toFeeTerms() {
        return new FeeTerms(feeStartDate, investmentPeriodEnd, investmentPeriodRate,
                postInvestmentPeriodRate, hurdleRate, carryRate, catchUpRate);
    }

    public Long getInvestmentId() { return investmentId; }
    public LocalDate getFeeStartDate() { return feeStartDate; }
    public LocalDate getInvestmentPeriodEnd() { return investmentPeriodEnd; }
    public BigDecimal getInvestmentPeriodRate() { return investmentPeriodRate; }
    public BigDecimal getPostInvestmentPeriodRate() { return postInvestmentPeriodRate; }
    public BigDecimal getHurdleRate() { return hurdleRate; }
    public BigDecimal getCarryRate() { return carryRate; }
    public BigDecimal getCatchUpRate() { return catchUpRate; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}