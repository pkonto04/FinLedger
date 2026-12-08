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

    // Owner of the key: uniqueness is per (user_id, idempotency_key)
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "idempotency_key", nullable = false, length = 100)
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

    public IdempotencyKey(Long userId, String idempotencyKey, String requestHash) {
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.status = IdempotencyStatus.IN_PROGRESS;
        this.claimToken = UUID.randomUUID();
        this.createdAt = LocalDateTime.now();
    }

    public Long getUserId() { return userId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public IdempotencyStatus getStatus() { return status; }
    public UUID getTransferReferenceId() { return transferReferenceId; }
    public UUID getClaimToken() { return claimToken; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}