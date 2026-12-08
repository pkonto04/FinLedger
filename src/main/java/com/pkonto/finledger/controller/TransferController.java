package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.ReversalResponse;
import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.dto.TransferResponse;
import com.pkonto.finledger.security.CurrentUser;
import com.pkonto.finledger.service.IdempotentTransferService;
import com.pkonto.finledger.service.RetryingTransferService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Tag(
        name = "Transfers",
        description = "Transfer funds from your accounts, and reverse transfers"
)
@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private static final int MAX_KEY_LENGTH = 100;

    private final RetryingTransferService retryingTransferService;
    private final IdempotentTransferService idempotentTransferService;

    public TransferController(RetryingTransferService retryingTransferService,
                              IdempotentTransferService idempotentTransferService) {
        this.retryingTransferService = retryingTransferService;
        this.idempotentTransferService = idempotentTransferService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> transfer(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {

        Long userId = CurrentUser.id(jwt);

        // No key: plain transfer
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            UUID transferReferenceId = retryingTransferService.transfer(userId, request);
            return ResponseEntity
                    .status(HttpStatus.CREATED)
                    .body(TransferResponse.from(transferReferenceId, request));
        }

        if (idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be at most " + MAX_KEY_LENGTH + " characters");
        }

        IdempotentTransferService.TransferResult result =
                idempotentTransferService.transfer(userId, idempotencyKey, request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .header("Idempotent-Replayed", String.valueOf(result.replayed()))
                .body(result.response());
    }

    @PostMapping("/{transferReferenceId}/reversal")
    public ResponseEntity<ReversalResponse> reverse(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID transferReferenceId) {

        ReversalResponse response =
                retryingTransferService.reverse(CurrentUser.id(jwt), transferReferenceId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
}