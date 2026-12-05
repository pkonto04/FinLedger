package com.pkonto.finledger.controller;

import com.pkonto.finledger.dto.CreateAccountRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;




@Tag(
        name = "Accounts",
        description = "Create and retrieve financial accounts"
)
@RestController
//Request accounts through api to db
@RequestMapping("/api/accounts")

public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService){
    this.accountService=accountService;
    }

    @PostMapping
    public ResponseEntity<Account> createAccount(
            @Valid @RequestBody CreateAccountRequest request) {

        Account account = accountService.createAccount(
                request.getOwner(),
                request.getCurrency()
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(account);
    }


    @GetMapping
    public List<Account> getAllAccounts(){
        return accountService.getAllAccounts();
    }
    @GetMapping({"/{id}"})
    public Account getAccountById(@PathVariable Long id){
        return accountService.getAccountById(id);
    }
}
