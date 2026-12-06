package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.dto.TransferResponse;
import com.pkonto.finledger.service.IdempotentTransferService;
import com.pkonto.finledger.service.RetryingTransferService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import com.pkonto.finledger.dto.ReversalResponse;

@Tag(
        name = "Transfers",
        description = "Transfer funds between accounts"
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
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {

        // No key: plain transfer, as before
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            UUID transferReferenceId = retryingTransferService.transfer(request);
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
                idempotentTransferService.transfer(idempotencyKey, request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .header("Idempotent-Replayed", String.valueOf(result.replayed()))
                .body(result.response());
    }
    @PostMapping("/{transferReferenceId}/reversal")
    public ResponseEntity<ReversalResponse> reverse(
            @PathVariable UUID transferReferenceId) {

        ReversalResponse response = retryingTransferService.reverse(transferReferenceId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
}