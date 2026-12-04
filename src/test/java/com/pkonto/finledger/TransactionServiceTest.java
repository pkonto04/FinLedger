package com.pkonto.finledger;

import org.junit.jupiter.api.Test;
import com.pkonto.finledger.dto.CreateTransactionRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import com.pkonto.finledger.service.TransactionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private AccountRepository accountRepository;

    private TransactionService transactionService;

    @BeforeEach
    void setUp() {
        transactionService = new TransactionService(
                transactionRepository,
                accountRepository
        );
    }

    @Test
    void creditShouldIncreaseAccountBalance() {

        Account account = new Account(
                "Demo User",
                new BigDecimal("500.00"),
                "EUR"
        );

        CreateTransactionRequest request =
                new CreateTransactionRequest();

        request.setAmount(new BigDecimal("100.00"));
        request.setType(TransactionType.CREDIT);

        when(accountRepository.findById(1L))
                .thenReturn(Optional.of(account));

        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

        transactionService.createTransaction(1L, request);

        assertEquals(0,account.getBalance().compareTo(new BigDecimal("600.00")));

        verify(accountRepository).save(account);
        verify(transactionRepository).save(any(Transaction.class));
    }
    @Test
    void debitShouldDecreaseAccountBalance() {

        Account account = new Account(
                "Demo User",
                new BigDecimal("500.00"),
                "EUR"
        );

        CreateTransactionRequest request =
                new CreateTransactionRequest();

        request.setAmount(new BigDecimal("150.00"));
        request.setType(TransactionType.DEBIT);

        when(accountRepository.findById(1L))
                .thenReturn(Optional.of(account));

        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        transactionService.createTransaction(1L, request);

        assertEquals(
                0,
                account.getBalance()
                        .compareTo(new BigDecimal("350.00"))
        );

        verify(accountRepository).save(account);
        verify(transactionRepository).save(any(Transaction.class));
    }
    @Test
    void debitShouldFailWhenFundsAreInsufficient() {

        Account account = new Account(
                "Demo User",
                new BigDecimal("500.00"),
                "EUR"
        );

        CreateTransactionRequest request =
                new CreateTransactionRequest();

        request.setAmount(new BigDecimal("800.00"));
        request.setType(TransactionType.DEBIT);

        when(accountRepository.findById(1L))
                .thenReturn(Optional.of(account));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> transactionService.createTransaction(1L, request)
                );

        assertEquals(
                "Insufficient funds",
                exception.getReason()
        );

        assertEquals(
                0,
                account.getBalance()
                        .compareTo(new BigDecimal("500.00"))
        );

        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }
}