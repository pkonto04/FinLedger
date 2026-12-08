package com.pkonto.finledger.service;

import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.repository.AccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public Account createAccount(Long userId, String owner, String currency) {
        return accountRepository.save(new Account(userId, owner, BigDecimal.ZERO, currency));
    }

    @Transactional(readOnly = true)
    public List<Account> getAccountsForUser(Long userId) {
        return accountRepository.findByUserIdOrderByIdAsc(userId);
    }

    // Someone else's account is reported as "not found": we don't confirm it exists
    @Transactional(readOnly = true)
    public Account getAccountForUser(Long userId, Long accountId) {
        return accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));
    }
}