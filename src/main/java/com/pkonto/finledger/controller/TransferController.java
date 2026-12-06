package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.dto.TransferResponse;
import com.pkonto.finledger.service.RetryingTransferService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Tag(
        name = "Transfers",
        description = "Transfer funds between accounts"
)
@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final RetryingTransferService retryingTransferService;

    public TransferController(RetryingTransferService retryingTransferService) {
        this.retryingTransferService = retryingTransferService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> transfer(
            @Valid @RequestBody TransferRequest request) {

        UUID transferReferenceId = retryingTransferService.transfer(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(TransferResponse.from(transferReferenceId, request));
    }
}