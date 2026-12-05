package com.pkonto.finledger.dto;

import com.pkonto.finledger.entity.Account;

import java.math.BigDecimal;

public class AccountResponse {

    private final Long id;
    private final String owner;
    private final BigDecimal balance;
    private final String currency;

    public AccountResponse(Account account) {
        this.id = account.getId();
        this.owner = account.getOwner();
        this.balance = account.getBalance();
        this.currency = account.getCurrency();
    }

    public Long getId() {
        return id;
    }

    public String getOwner() {
        return owner;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public String getCurrency() {
        return currency;
    }
}
