package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class TransactionResponse {

    private Long id;
    private BigDecimal amount;
    private TransactionType type;
    private LocalDateTime createdAt;
    private Long accountId;

    public TransactionResponse(Transaction transaction) {
        this.id = transaction.getId();
        this.amount = transaction.getAmount();
        this.type = transaction.getType();
        this.createdAt = transaction.getCreatedAt();
        this.accountId = transaction.getAccount().getId();
    }

    public Long getId() {
        return id;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public TransactionType getType() {
        return type;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public Long getAccountId() {
        return accountId;
    }
}