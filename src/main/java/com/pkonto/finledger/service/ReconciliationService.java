package com.pkonto.finledger.service;

import com.pkonto.finledger.dto.ReconciliationRunResponse;
import com.pkonto.finledger.dto.ReconciliationRunSummary;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.ReconciliationRun;
import com.pkonto.finledger.reconciliation.LedgerEntry;
import com.pkonto.finledger.reconciliation.ReconciliationEngine;
import com.pkonto.finledger.reconciliation.ReconciliationResult;
import com.pkonto.finledger.reconciliation.StatementCsvParser;
import com.pkonto.finledger.reconciliation.StatementLine;
import com.pkonto.finledger.reconciliation.StatementParseException;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.ReconciliationRunRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.Reader;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class ReconciliationService {

    private static final long MAX_PERIOD_DAYS = 366;
    private static final int MAX_TEXT_LENGTH = 255;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final ReconciliationRunRepository runRepository;
    private final StatementCsvParser parser;
    private final ReconciliationEngine engine;

    public ReconciliationService(AccountRepository accountRepository,
                                 TransactionRepository transactionRepository,
                                 ReconciliationRunRepository runRepository,
                                 StatementCsvParser parser,
                                 ReconciliationEngine engine) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.runRepository = runRepository;
        this.parser = parser;
        this.engine = engine;
    }

    /**
     * Reconciles an uploaded statement against the account's ledger for [from, to] (whole days).
     * All-or-nothing: an invalid file saves nothing.
     */
    @Transactional
    public ReconciliationRunResponse reconcile(Long userId, Long accountId, LocalDate from, LocalDate to,
                                               String fileName, Reader statement) {

        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'to' must be on or after 'from'");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_PERIOD_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The period may be at most " + MAX_PERIOD_DAYS + " days");
        }

        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));

        List<StatementLine> lines = parser.parse(statement);   // invalid file -> StatementParseException -> 400
        validateAgainstPeriod(lines, from, to);

        // Whole days: from 00:00 on 'from' up to (not including) 00:00 the day after 'to'
        List<LedgerEntry> ledger = transactionRepository
                .findForPeriod(accountId, from.atStartOfDay(), to.plusDays(1).atStartOfDay())
                .stream()
                .map(t -> new LedgerEntry(
                        t.getId(),
                        t.getCreatedAt().toLocalDate(),
                        t.getType(),
                        t.getAmount(),
                        t.getTransferReferenceId()))
                .toList();

        ReconciliationResult result = engine.reconcile(lines, ledger);

        ReconciliationRun run = runRepository.save(new ReconciliationRun(
                account.getId(), userId, from, to, cleanFileName(fileName),
                lines.size(), ledger.size(), result));

        return ReconciliationRunResponse.from(run);
    }

    @Transactional(readOnly = true)
    public List<ReconciliationRunSummary> listRuns(Long userId, Long accountId) {
        requireOwnedAccount(userId, accountId);
        return runRepository.findByAccountIdOrderByCreatedAtDescIdDesc(accountId)
                .stream()
                .map(ReconciliationRunSummary::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReconciliationRunResponse getRun(Long userId, Long accountId, Long runId) {
        requireOwnedAccount(userId, accountId);
        ReconciliationRun run = runRepository.findByIdAndAccountId(runId, accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Reconciliation run not found"));
        return ReconciliationRunResponse.from(run);   // items load inside this transaction
    }

    // ---------- helpers ----------

    private void requireOwnedAccount(Long userId, Long accountId) {
        if (!accountRepository.existsByIdAndUserId(accountId, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
        }
    }

    // Lines outside the period would only show up as misleading breaks, so reject them instead
    private static void validateAgainstPeriod(List<StatementLine> lines, LocalDate from, LocalDate to) {
        List<String> errors = new ArrayList<>();
        for (StatementLine line : lines) {
            String at = "line " + line.lineNumber() + ": ";
            if (line.valueDate().isBefore(from) || line.valueDate().isAfter(to)) {
                errors.add(at + "value_date " + line.valueDate()
                        + " is outside the period " + from + " to " + to);
            }
            if (line.externalId().length() > MAX_TEXT_LENGTH) {
                errors.add(at + "external_id is longer than " + MAX_TEXT_LENGTH + " characters");
            }
            if (line.reference() != null && line.reference().length() > MAX_TEXT_LENGTH) {
                errors.add(at + "reference is longer than " + MAX_TEXT_LENGTH + " characters");
            }
        }
        if (!errors.isEmpty()) {
            throw new StatementParseException(errors);
        }
    }

    // Browsers may send a full path ("C:\Users\...\statement.csv"); keep only the name
    private static String cleanFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return null;
        }
        String name = fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1);
        return name.length() > MAX_TEXT_LENGTH ? name.substring(0, MAX_TEXT_LENGTH) : name;
    }
}