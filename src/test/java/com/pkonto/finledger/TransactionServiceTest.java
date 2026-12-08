package com.pkonto.finledger;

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

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

    private static final Long USER_ID = 7L;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private AccountRepository accountRepository;

    private TransactionService transactionService;

    @BeforeEach
    void setUp() {
        transactionService = new TransactionService(transactionRepository, accountRepository);
    }

    private static CreateTransactionRequest request(String amount, TransactionType type) {
        CreateTransactionRequest request = new CreateTransactionRequest();
        request.setAmount(new BigDecimal(amount));
        request.setType(type);
        return request;
    }

    @Test
    void creditShouldIncreaseAccountBalance() {
        Account account = new Account(USER_ID, "Demo User", new BigDecimal("500.00"), "EUR");

        when(accountRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(account));
        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        transactionService.createTransaction(USER_ID, 1L, request("100.00", TransactionType.CREDIT));

        assertEquals(0, account.getBalance().compareTo(new BigDecimal("600.00")));
        verify(accountRepository).save(account);
        verify(transactionRepository).save(any(Transaction.class));
    }

    @Test
    void debitShouldDecreaseAccountBalance() {
        Account account = new Account(USER_ID, "Demo User", new BigDecimal("500.00"), "EUR");

        when(accountRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(account));
        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        transactionService.createTransaction(USER_ID, 1L, request("150.00", TransactionType.DEBIT));

        assertEquals(0, account.getBalance().compareTo(new BigDecimal("350.00")));
        verify(accountRepository).save(account);
        verify(transactionRepository).save(any(Transaction.class));
    }

    @Test
    void debitShouldFailWhenFundsAreInsufficient() {
        Account account = new Account(USER_ID, "Demo User", new BigDecimal("500.00"), "EUR");

        when(accountRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.of(account));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> transactionService.createTransaction(
                        USER_ID, 1L, request("800.00", TransactionType.DEBIT)));

        assertEquals("Insufficient funds", exception.getReason());
        assertEquals(0, account.getBalance().compareTo(new BigDecimal("500.00")));
        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    void someoneElsesAccountIsNotFound() {
        // The repository finds no account with this id belonging to this user
        when(accountRepository.findByIdAndUserId(1L, USER_ID)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> transactionService.createTransaction(
                        USER_ID, 1L, request("100.00", TransactionType.CREDIT)));

        assertEquals(404, exception.getStatusCode().value());
        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }
}