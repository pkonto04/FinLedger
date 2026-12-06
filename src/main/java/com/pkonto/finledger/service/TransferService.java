package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;

@Service
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public TransferService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository) {

        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public UUID transfer(TransferRequest request) {

        if (request.getFromAccountId().equals(request.getToAccountId())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cannot transfer to the same account"
            );
        }

        Account fromAccount = accountRepository
                .findById(request.getFromAccountId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Source account not found"
                        )
                );

        Account toAccount = accountRepository
                .findById(request.getToAccountId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Destination account not found"
                        )
                );

        if (!fromAccount.getCurrency()
                .equals(toAccount.getCurrency())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Accounts must use the same currency"
            );
        }

        if (fromAccount.getBalance()
                .compareTo(request.getAmount()) < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Insufficient funds"
            );
        }

        fromAccount.debit(request.getAmount());
        toAccount.credit(request.getAmount());

        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        UUID transferReferenceId = UUID.randomUUID();

        Transaction debitTransaction = new Transaction(
                request.getAmount(),
                TransactionType.DEBIT,
                fromAccount,
                transferReferenceId
        );

        Transaction creditTransaction = new Transaction(
                request.getAmount(),
                TransactionType.CREDIT,
                toAccount,
                transferReferenceId
        );

        transactionRepository.save(debitTransaction);
        transactionRepository.save(creditTransaction);

        return transferReferenceId;
    }
}