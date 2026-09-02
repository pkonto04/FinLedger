package com.pkonto.finledger.dto;

import java.math.BigDecimal;

public class AccountResponse {
private Long id;
private String owner;
private BigDecimal balance;
private String currency;

public AccountResponse(Long id, String owner, BigDecimal balance,String currency){
    this.id=id;
    this.owner=owner;
    this.balance=balance;
    this.currency=currency;

}
public Long getId(){
    return id;
}
public String getOwner(){
    return owner;
}
public BigDecimal getBalance(){
    return balance;
}
public String getCurrency(){
    return currency;
}

}
