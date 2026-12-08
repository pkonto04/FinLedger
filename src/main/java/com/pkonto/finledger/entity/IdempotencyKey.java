package com.pkonto.finledger.entity;

import com.pkonto.finledger.enums.IdempotencyStatus;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The unique constraint is what stops two requests claiming the same key
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    // SHA-256 of the request, to detect the same key reused for a different transfer
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IdempotencyStatus status;

    @Column(name = "transfer_reference_id")
    private UUID transferReferenceId;

    // Fencing token: only the current owner of the claim may complete or release it
    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected IdempotencyKey() {
    }

    public IdempotencyKey(String idempotencyKey, String requestHash) {
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.status = IdempotencyStatus.IN_PROGRESS;
        this.createdAt = LocalDateTime.now();
        this.claimToken = UUID.randomUUID();
    }

    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public IdempotencyStatus getStatus() { return status; }
    public UUID getTransferReferenceId() { return transferReferenceId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public UUID getClaimToken() { return claimToken; }
}