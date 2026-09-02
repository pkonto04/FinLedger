package com.pkonto.finledger.service;

import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AccountService {
    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository){
            this.accountRepository=accountRepository;
    }

    public Account createAccount(String owner, String currency){
        Account account= new Account(
                owner,
                BigDecimal.ZERO,
                currency
        );
        return accountRepository.save(account);
    }

    public List<Account>getAllAccounts(){
        return accountRepository.findAll();
    }

    public Account getAccountById(Long id){
        return accountRepository.findById(id).orElseThrow(()->
                new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Account not found")
        );
    }
}
