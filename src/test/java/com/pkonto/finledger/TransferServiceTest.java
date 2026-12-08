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

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long OTHER_USER_ID = 8L;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    private TransferService transferService;

    @BeforeEach
    void setUp() {
        transferService = new TransferService(accountRepository, transactionRepository);
    }

    private static TransferRequest request(String amount) {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(new BigDecimal(amount));
        return request;
    }

    @Test
    void transferShouldMoveMoneyBetweenAccounts() {
        Account fromAccount = new Account(USER_ID, "Demo User", new BigDecimal("1000.00"), "EUR");
        Account toAccount = new Account(OTHER_USER_ID, "Alice", new BigDecimal("200.00"), "EUR");

        when(accountRepository.existsByIdAndUserId(1L, USER_ID)).thenReturn(true);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(toAccount));

        transferService.transfer(USER_ID, request("300.00"));

        assertEquals(0, fromAccount.getBalance().compareTo(new BigDecimal("700.00")));
        assertEquals(0, toAccount.getBalance().compareTo(new BigDecimal("500.00")));
        verify(accountRepository).save(fromAccount);
        verify(accountRepository).save(toAccount);
        verify(transactionRepository, times(2)).save(any(Transaction.class));
    }

    @Test
    void transferShouldFailWhenFundsAreInsufficient() {
        Account fromAccount = new Account(USER_ID, "Demo User", new BigDecimal("100.00"), "EUR");
        Account toAccount = new Account(OTHER_USER_ID, "Alice", new BigDecimal("200.00"), "EUR");

        when(accountRepository.existsByIdAndUserId(1L, USER_ID)).thenReturn(true);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findById(2L)).thenReturn(Optional.of(toAccount));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> transferService.transfer(USER_ID, request("500.00")));

        assertEquals("Insufficient funds", exception.getReason());
        assertEquals(0, fromAccount.getBalance().compareTo(new BigDecimal("100.00")));
        assertEquals(0, toAccount.getBalance().compareTo(new BigDecimal("200.00")));
        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    @Test
    void transferFromSomeoneElsesAccountIsNotFound() {
        when(accountRepository.existsByIdAndUserId(1L, USER_ID)).thenReturn(false);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> transferService.transfer(USER_ID, request("10.00")));

        assertEquals(404, exception.getStatusCode().value());
        assertEquals("Source account not found", exception.getReason());
        verify(accountRepository, never()).findById(any());
        verify(accountRepository, never()).save(any(Account.class));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }
}