package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.AccountResponse;
import com.pkonto.finledger.dto.CreateAccountRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.service.AccountService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(
        name = "Accounts",
        description = "Create and retrieve financial accounts"
)
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request) {

        Account account = accountService.createAccount(
                request.getOwner(),
                request.getCurrency()
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new AccountResponse(account));
    }

    @GetMapping
    public List<AccountResponse> getAllAccounts() {
        return accountService.getAllAccounts()
                .stream()
                .map(AccountResponse::new)
                .toList();
    }

    @GetMapping("/{id}")
    public AccountResponse getAccountById(@PathVariable Long id) {
        return new AccountResponse(accountService.getAccountById(id));
    }
}
