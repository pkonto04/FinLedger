package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.dto.TransferResponse;
import com.pkonto.finledger.entity.IdempotencyKey;
import com.pkonto.finledger.enums.IdempotencyStatus;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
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
import java.util.HexFormat;
import java.util.UUID;

/**
 * Executes a transfer at most once per Idempotency-Key.
 *
 * Not @Transactional: it manages its own transactions with TransactionTemplate so that
 *  1. claiming the key commits on its own (other requests see it immediately), and
 *  2. the transfer and marking the key COMPLETED commit together, atomically.
 */
@Service
public class IdempotentTransferService {

    public record TransferResult(TransferResponse response, boolean replayed) {}

    private final TransferService transferService;
    private final IdempotencyKeyRepository keyRepository;
    private final OptimisticLockRetry retry;
    private final TransactionTemplate tx;

    public IdempotentTransferService(TransferService transferService,
                                     IdempotencyKeyRepository keyRepository,
                                     OptimisticLockRetry retry,
                                     PlatformTransactionManager transactionManager) {
        this.transferService = transferService;
        this.keyRepository = keyRepository;
        this.retry = retry;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public TransferResult transfer(String key, TransferRequest request) {
        String requestHash = hash(request);

        // 1. Claim the key. The unique constraint rejects a second claim.
        try {
            tx.executeWithoutResult(status ->
                    keyRepository.saveAndFlush(new IdempotencyKey(key, requestHash)));
        } catch (DataIntegrityViolationException alreadyClaimed) {
            return replay(key, requestHash, request);
        }

        // 2. Transfer + mark COMPLETED in ONE transaction, retried on lock conflicts.
        try {
            UUID transferReferenceId = retry.call(() -> tx.execute(status -> {
                UUID ref = transferService.transfer(request);   // joins this transaction
                keyRepository.findByIdempotencyKey(key).orElseThrow().complete(ref);
                return ref;
            }));
            return new TransferResult(TransferResponse.from(transferReferenceId, request), false);

        } catch (RuntimeException e) {
            // 3. Transfer failed and nothing was moved: free the key so the client can retry.
            tx.executeWithoutResult(status ->
                    keyRepository.findByIdempotencyKey(key).ifPresent(keyRepository::delete));
            throw e;
        }
    }

    private TransferResult replay(String key, String requestHash, TransferRequest request) {
        IdempotencyKey existing = keyRepository.findByIdempotencyKey(key)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A request with this Idempotency-Key just failed. Please retry."));

        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ResponseStatusException(
                    HttpStatusCode.valueOf(422),
                    "Idempotency-Key was already used with a different request");
        }

        if (existing.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A request with this Idempotency-Key is still being processed");
        }

        return new TransferResult(
                TransferResponse.from(existing.getTransferReferenceId(), request), true);
    }

    // 300, 300.0 and 300.00 hash the same
    private static String hash(TransferRequest request) {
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