package com.pkonto.finledger.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One commitment to one fund, owned by a user. */
@Entity
@Table(name = "fund_investments")
public class FundInvestment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "fund_name", nullable = false, length = 200)
    private String fundName;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private BigDecimal commitment;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected FundInvestment() {
    }

    public FundInvestment(Long userId, String fundName, String currency, BigDecimal commitment) {
        this.userId = userId;
        this.fundName = fundName;
        this.currency = currency;
        this.commitment = commitment;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getFundName() { return fundName; }
    public String getCurrency() { return currency; }
    public BigDecimal getCommitment() { return commitment; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}