package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/accounts/{accountId}/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping
    public Transaction createTransaction(
            @PathVariable Long accountId,
            @Valid @RequestBody CreateTransactionRequest request) {

        return transactionService.createTransaction(accountId, request);
    }
}