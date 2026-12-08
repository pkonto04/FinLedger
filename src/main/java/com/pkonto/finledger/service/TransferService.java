package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.ReversalResponse;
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

import java.math.BigDecimal;
import java.util.List;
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
    public UUID transfer(Long userId, TransferRequest request) {

        // You can only send money FROM your own account; the destination can be anyone's
        if (!accountRepository.existsByIdAndUserId(request.getFromAccountId(), userId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Source account not found"
            );
        }

        return executeTransfer(
                request.getFromAccountId(),
                request.getToAccountId(),
                request.getAmount(),
                null
        );
    }

    /**
     * Undoes a transfer by recording an opposite transfer. History is never edited or deleted.
     */
    @Transactional
    public ReversalResponse reverse(Long userId, UUID originalReferenceId) {

        List<Transaction> legs =
                transactionRepository.findByTransferReferenceId(originalReferenceId);

        if (legs.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Transfer not found"
            );
        }

        Transaction debitLeg = findLeg(legs, TransactionType.DEBIT);
        Transaction creditLeg = findLeg(legs, TransactionType.CREDIT);

        // Only the original sender may reverse; for anyone else the transfer "doesn't exist"
        if (!userId.equals(debitLeg.getAccount().getUserId())) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Transfer not found"
            );
        }

        if (debitLeg.getReversesTransferReferenceId() != null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A reversal cannot itself be reversed"
            );
        }

        if (transactionRepository.existsByReversesTransferReferenceId(originalReferenceId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Transfer has already been reversed"
            );
        }

        // Money goes back: original receiver -> original sender
        Long fromAccountId = creditLeg.getAccount().getId();
        Long toAccountId = debitLeg.getAccount().getId();
        BigDecimal amount = debitLeg.getAmount();

        UUID reversalReferenceId =
                executeTransfer(fromAccountId, toAccountId, amount, originalReferenceId);

        return new ReversalResponse(
                reversalReferenceId,
                originalReferenceId,
                fromAccountId,
                toAccountId,
                amount
        );
    }

    // Shared by transfers and reversals: same validations, same locking, same ledger entries
    private UUID executeTransfer(Long fromAccountId, Long toAccountId,
                                 BigDecimal amount, UUID reversesReferenceId) {

        if (fromAccountId.equals(toAccountId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cannot transfer to the same account"
            );
        }

        Account fromAccount = accountRepository
                .findById(fromAccountId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Source account not found"
                        )
                );

        Account toAccount = accountRepository
                .findById(toAccountId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Destination account not found"
                        )
                );

        if (!fromAccount.getCurrency().equals(toAccount.getCurrency())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Accounts must use the same currency"
            );
        }

        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Insufficient funds"
            );
        }

        fromAccount.debit(amount);
        toAccount.credit(amount);

        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        UUID transferReferenceId = UUID.randomUUID();

        transactionRepository.save(new Transaction(
                amount, TransactionType.DEBIT, fromAccount,
                transferReferenceId, reversesReferenceId));

        transactionRepository.save(new Transaction(
                amount, TransactionType.CREDIT, toAccount,
                transferReferenceId, reversesReferenceId));

        return transferReferenceId;
    }

    private static Transaction findLeg(List<Transaction> legs, TransactionType type) {
        return legs.stream()
                .filter(t -> t.getType() == type)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Transfer is missing its " + type + " leg"));
    }
}