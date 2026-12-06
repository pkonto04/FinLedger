package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.pkonto.finledger.dto.TransactionResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.pkonto.finledger.service.OptimisticLockRetry;
import com.pkonto.finledger.dto.PageResponse;
import com.pkonto.finledger.enums.TransactionType;


@Tag(
        name = "Transactions",
        description = "Credit, debit and retrieve account transactions"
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
            @PathVariable Long accountId,
            @Valid @RequestBody CreateTransactionRequest request) {

        Transaction transaction = retry.call(() ->
                transactionService.createTransaction(accountId, request));

        TransactionResponse response =
                new TransactionResponse(transaction);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }
        @GetMapping
        public PageResponse<TransactionResponse> getTransactions(
                @PathVariable Long accountId,
                @RequestParam(required = false) TransactionType type,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size) {

            return transactionService.getTransactionsForAccount(accountId, type, page, size);
        }
}
