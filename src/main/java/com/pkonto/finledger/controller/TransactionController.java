package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.dto.PageResponse;
import com.pkonto.finledger.dto.TransactionResponse;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.security.CurrentUser;
import com.pkonto.finledger.service.OptimisticLockRetry;
import com.pkonto.finledger.service.TransactionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@Tag(
        name = "Transactions",
        description = "Credit, debit and retrieve transactions on your accounts"
)
@RestController
@RequestMapping("/api/accounts/{accountId}/transactions")
public class TransactionController {

    private final TransactionService transactionService;
    private final OptimisticLockRetry retry;

    public TransactionController(TransactionService transactionService,
                                 OptimisticLockRetry retry) {
        this.transactionService = transactionService;
        this.retry = retry;
    }

    @PostMapping
    public ResponseEntity<TransactionResponse> createTransaction(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long accountId,
            @Valid @RequestBody CreateTransactionRequest request) {

        Long userId = CurrentUser.id(jwt);

        Transaction transaction = retry.call(() ->
                transactionService.createTransaction(userId, accountId, request));

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new TransactionResponse(transaction));
    }

    @GetMapping
    public PageResponse<TransactionResponse> getTransactions(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long accountId,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        return transactionService.getTransactionsForAccount(
                CurrentUser.id(jwt), accountId, type, page, size);
    }
}