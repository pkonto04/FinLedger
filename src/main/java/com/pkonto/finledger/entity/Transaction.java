package com.pkonto.finledger.entity;

import com.pkonto.finledger.enums.TransactionType;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private TransactionType type;

    private LocalDateTime createdAt;

    @ManyToOne
    @JoinColumn(name = "account_id")
    private Account account;

    // Shared by the DEBIT and CREDIT legs of one transfer; null for plain credits/debits
    @Column(name = "transfer_reference_id")
    private UUID transferReferenceId;

    // Set only on reversal legs: the transfer this entry undoes
    @Column(name = "reverses_transfer_reference_id")
    private UUID reversesTransferReferenceId;

    public Transaction() {
    }

    public Transaction(BigDecimal amount, TransactionType type, Account account) {
        this(amount, type, account, null, null);
    }

    public Transaction(BigDecimal amount, TransactionType type, Account account,
                       UUID transferReferenceId) {
        this(amount, type, account, transferReferenceId, null);
    }

    public Transaction(BigDecimal amount, TransactionType type, Account account,
                       UUID transferReferenceId, UUID reversesTransferReferenceId) {
        this.amount = amount;
        this.type = type;
        this.account = account;
        this.transferReferenceId = transferReferenceId;
        this.reversesTransferReferenceId = reversesTransferReferenceId;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public BigDecimal getAmount() { return amount; }
    public TransactionType getType() { return type; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public Account getAccount() { return account; }
    public UUID getTransferReferenceId() { return transferReferenceId; }
    public UUID getReversesTransferReferenceId() { return reversesTransferReferenceId; }
}