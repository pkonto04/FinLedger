package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.dto.TransferResponse;
import com.pkonto.finledger.entity.IdempotencyKey;
import com.pkonto.finledger.enums.IdempotencyStatus;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Executes a transfer at most once per (user, Idempotency-Key).
 *
 * Not @Transactional: it manages its own transactions so that
 *  1. claiming a key commits on its own (other requests see it immediately), and
 *  2. the transfer and marking the key COMPLETED commit together, atomically,
 *     guarded by a fencing token so a taken-over claim can never complete.
 */
@Service
public class IdempotentTransferService {

    public record TransferResult(TransferResponse response, boolean replayed) {}

    private final TransferService transferService;
    private final IdempotencyKeyRepository keyRepository;
    private final OptimisticLockRetry retry;
    private final TransactionTemplate tx;
    private final Duration inProgressTimeout;

    public IdempotentTransferService(
            TransferService transferService,
            IdempotencyKeyRepository keyRepository,
            OptimisticLockRetry retry,
            PlatformTransactionManager transactionManager,
            @Value("${finledger.idempotency.in-progress-timeout:PT5M}") Duration inProgressTimeout) {

        this.transferService = transferService;
        this.keyRepository = keyRepository;
        this.retry = retry;
        this.tx = new TransactionTemplate(transactionManager);
        this.inProgressTimeout = inProgressTimeout;
    }

    public TransferResult transfer(Long userId, String key, TransferRequest request) {
        String requestHash = hash(request);
        UUID claimToken;

        try {
            // 1. Claim the key. The (user_id, key) unique constraint rejects a second claim.
            claimToken = tx.execute(status ->
                    keyRepository.saveAndFlush(new IdempotencyKey(userId, key, requestHash)).getClaimToken());

        } catch (DataIntegrityViolationException alreadyClaimed) {
            IdempotencyKey existing = keyRepository.findByUserIdAndIdempotencyKey(userId, key)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "A request with this Idempotency-Key just failed. Please retry."));

            if (!existing.getRequestHash().equals(requestHash)) {
                throw new ResponseStatusException(
                        HttpStatusCode.valueOf(422),
                        "Idempotency-Key was already used with a different request");
            }

            if (existing.getStatus() == IdempotencyStatus.COMPLETED) {
                return new TransferResult(
                        TransferResponse.from(existing.getTransferReferenceId(), request), true);
            }

            // IN_PROGRESS: still running, or abandoned by a request that crashed?
            claimToken = takeOverIfStale(userId, key);
            if (claimToken == null) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A request with this Idempotency-Key is still being processed");
            }
        }

        return executeClaimed(userId, key, claimToken, request);
    }

    private UUID takeOverIfStale(Long userId, String key) {
        UUID newToken = UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();

        Integer updated = tx.execute(status ->
                keyRepository.takeOverStale(userId, key, newToken, now, now.minus(inProgressTimeout)));

        return (updated != null && updated == 1) ? newToken : null;
    }

    private TransferResult executeClaimed(Long userId, String key, UUID claimToken, TransferRequest request) {
        try {
            // 2. Transfer + complete the key in ONE transaction, retried on lock conflicts.
            UUID transferReferenceId = retry.call(() -> tx.execute(status -> {

                UUID ref = transferService.transfer(userId, request);   // joins this transaction

                // Fencing check: only the current owner of the claim may complete it.
                // If it was taken over, throwing here rolls back the transfer above.
                if (keyRepository.completeIfOwned(key, claimToken, ref) != 1) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "This Idempotency-Key was taken over by another request");
                }
                return ref;
            }));

            return new TransferResult(TransferResponse.from(transferReferenceId, request), false);

        } catch (RuntimeException e) {
            // 3. Nothing was moved: free the key so the client can retry (only if still ours).
            tx.executeWithoutResult(status -> keyRepository.releaseIfOwned(key, claimToken));
            throw e;
        }
    }

    // 300, 300.0 and 300.00 hash the same. Public so tests can build matching keys.
    public static String hash(TransferRequest request) {
        String canonical = request.getFromAccountId() + "|"
                + request.getToAccountId() + "|"
                + request.getAmount().stripTrailingZeros().toPlainString();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}