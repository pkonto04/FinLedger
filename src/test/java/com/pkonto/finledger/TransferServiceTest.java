package com.pkonto.finledger;

import com.pkonto.finledger.dto.TransferRequest;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import com.pkonto.finledger.service.TransferService;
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
class TransferServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    private TransferService transferService;

    @BeforeEach
    void setUp() {
        transferService = new TransferService(
                accountRepository,
                transactionRepository
        );
    }

    @Test
    void transferShouldMoveMoneyBetweenAccounts() {

        Account fromAccount = new Account(
                "Demo User",
                new BigDecimal("1000.00"),
                "EUR"
        );

        Account toAccount = new Account(
                "Alice",
                new BigDecimal("200.00"),
                "EUR"
        );

        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(new BigDecimal("300.00"));

        when(accountRepository.findById(1L))
                .thenReturn(Optional.of(fromAccount));

        when(accountRepository.findById(2L))
                .thenReturn(Optional.of(toAccount));

        transferService.transfer(request);

        assertEquals(
                0,
                fromAccount.getBalance()
                        .compareTo(new BigDecimal("700.00"))
        );

        assertEquals(
                0,
                toAccount.getBalance()
                        .compareTo(new BigDecimal("500.00"))
        );

        verify(accountRepository).save(fromAccount);
        verify(accountRepository).save(toAccount);

        verify(
                transactionRepository,
                times(2)
        ).save(any(Transaction.class));
    }
    @Test
    void transferShouldFailWhenFundsAreInsufficient() {

        Account fromAccount = new Account(
                "Demo User",
                new BigDecimal("100.00"),
                "EUR"
        );

        Account toAccount = new Account(
                "Alice",
                new BigDecimal("200.00"),
                "EUR"
        );

        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(new BigDecimal("500.00"));

        when(accountRepository.findById(1L))
                .thenReturn(Optional.of(fromAccount));

        when(accountRepository.findById(2L))
                .thenReturn(Optional.of(toAccount));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> transferService.transfer(request)
                );

        assertEquals(
                "Insufficient funds",
                exception.getReason()
        );

        assertEquals(
                0,
                fromAccount.getBalance()
                        .compareTo(new BigDecimal("100.00"))
        );

        assertEquals(
                0,
                toAccount.getBalance()
                        .compareTo(new BigDecimal("200.00"))
        );

        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }
}