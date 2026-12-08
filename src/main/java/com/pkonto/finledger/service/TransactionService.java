package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.dto.PageResponse;
import com.pkonto.finledger.dto.TransactionResponse;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TransactionService {

    private static final int MAX_PAGE_SIZE = 100;

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;

    public TransactionService(TransactionRepository transactionRepository,
                              AccountRepository accountRepository) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> getTransactionsForAccount(
            Long userId, Long accountId, TransactionType type, int page, int size) {

        if (page < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "page must be 0 or greater"
            );
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "size must be between 1 and " + MAX_PAGE_SIZE
            );
        }

        if (!accountRepository.existsByIdAndUserId(accountId, userId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found"
            );
        }

        // Newest first; id breaks ties so pages never overlap or skip rows
        Pageable pageable = PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));

        Page<Transaction> result = (type == null)
                ? transactionRepository.findByAccountId(accountId, pageable)
                : transactionRepository.findByAccountIdAndType(accountId, type, pageable);

        return PageResponse.from(result.map(TransactionResponse::new));
    }

    @Transactional
    public Transaction createTransaction(Long userId, Long accountId, CreateTransactionRequest request) {

        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Account not found"
                ));

        if (request.getType() == TransactionType.CREDIT) {
            account.credit(request.getAmount());
        } else if (request.getType() == TransactionType.DEBIT) {
            if (account.getBalance().compareTo(request.getAmount()) < 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Insufficient funds"
                );
            }
            account.debit(request.getAmount());
        }

        accountRepository.save(account);
        Transaction transaction = new Transaction(request.getAmount(), request.getType(), account);
        return transactionRepository.save(transaction);
    }
}