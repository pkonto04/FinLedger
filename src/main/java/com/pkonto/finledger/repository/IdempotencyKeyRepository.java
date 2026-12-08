package com.pkonto.finledger.repository;

import com.pkonto.finledger.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, Long> {

    Optional<IdempotencyKey> findByIdempotencyKey(String idempotencyKey);

    // Take over an abandoned claim. Returns 1 if this caller now owns it, 0 if not stale or someone else won.
    @Modifying
    @Query("""
            update IdempotencyKey k
               set k.claimToken = :newToken,
                   k.createdAt = :now
             where k.idempotencyKey = :key
               and k.status = com.pkonto.finledger.enums.IdempotencyStatus.IN_PROGRESS
               and k.createdAt < :staleBefore
            """)
    int takeOverStale(String key, UUID newToken, LocalDateTime now, LocalDateTime staleBefore);

    // Mark COMPLETED only if the caller still owns the claim (fencing token check).
    @Modifying
    @Query("""
            update IdempotencyKey k
               set k.status = com.pkonto.finledger.enums.IdempotencyStatus.COMPLETED,
                   k.transferReferenceId = :transferReferenceId
             where k.idempotencyKey = :key
               and k.claimToken = :claimToken
               and k.status = com.pkonto.finledger.enums.IdempotencyStatus.IN_PROGRESS
            """)
    int completeIfOwned(String key, UUID claimToken, UUID transferReferenceId);

    // Release a claim after a failed transfer, but never someone else's.
    @Modifying
    @Query("""
            delete from IdempotencyKey k
             where k.idempotencyKey = :key
               and k.claimToken = :claimToken
               and k.status = com.pkonto.finledger.enums.IdempotencyStatus.IN_PROGRESS
            """)
    int releaseIfOwned(String key, UUID claimToken);

    @Modifying
    @Query("delete from IdempotencyKey k where k.createdAt < :cutoff")
    int deleteCreatedBefore(LocalDateTime cutoff);
}