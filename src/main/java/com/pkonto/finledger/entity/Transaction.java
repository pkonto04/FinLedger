package com.pkonto.finledger.entity;

import com.pkonto.finledger.enums.TransactionType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name="transactions")
public class Transaction {
    @Id
    @GeneratedValue(strategy= GenerationType.IDENTITY)
    private Long id;

    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private TransactionType type;

    private LocalDateTime createdAt;

    @ManyToOne
    @JoinColumn(name="account_id")
    private Account account;

    public Transaction(){

    }
    public Transaction(BigDecimal amount,TransactionType type,Account account){
        this.amount=amount;
        this.type=type;
        this.account=account;
        this.createdAt=LocalDateTime.now();
    }

    //getters

    public Account getAccount(){
        return account;
    }
    public Long getId(){
        return id;
    }
    public BigDecimal getAmount(){
        return amount;
    }
    public LocalDateTime getCreatedAt(){
        return createdAt;
    }
    public TransactionType getType(){
        return type;
    }
}
