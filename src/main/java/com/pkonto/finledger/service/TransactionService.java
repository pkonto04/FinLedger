package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import com.pkonto.finledger.dto.TransactionResponse;
import java.util.List;

@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;

    public TransactionService(TransactionRepository transactionRepository,AccountRepository accountRepository){
        this.transactionRepository=transactionRepository;
        this.accountRepository=accountRepository;
    }
    public List<TransactionResponse> getTransactionsForAccount(Long accountId) {

        if (!accountRepository.existsById(accountId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found"
            );
        }

        return transactionRepository.findByAccountIdOrderByCreatedAtDesc(accountId).stream().map(TransactionResponse::new).toList();
    }

    @Transactional
    public Transaction createTransaction(Long accountId,CreateTransactionRequest request){
    Account account=accountRepository.findById(accountId)
            .orElseThrow(()->
                    new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Account not found"
                    )
             );
        if(request.getType()==TransactionType.CREDIT){
            account.credit(request.getAmount());
        }else if(request.getType()==TransactionType.DEBIT){
            if (account.getBalance()
                    .compareTo(request.getAmount())<0){
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Insufficient funds"
            );
            }
            account.debit(request.getAmount());
        }
        accountRepository.save(account);
        Transaction transaction=new Transaction(request.getAmount(),request.getType(),account);
        return transactionRepository.save(transaction);
    }
}
