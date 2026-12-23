package com.pkonto.finledger.demo;

import com.pkonto.finledger.dto.*;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.performance.FundCashFlowType;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Seeds a public demo user with example data, only when the "demo" profile is active.
 * On every start it resets that user's data, so the live demo cleans itself up.
 * Goes through the normal services, so demo data obeys the same rules as real requests.
 */
@Component
@Profile("demo")
public class DemoDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final AccountService accountService;
    private final TransactionService transactionService;
    private final TransferService transferService;
    private final ReconciliationService reconciliationService;
    private final InvestmentService investmentService;
    private final FeeService feeService;
    private final String username;
    private final String password;

    public DemoDataLoader(AppUserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          JdbcTemplate jdbcTemplate,
                          AccountService accountService,
                          TransactionService transactionService,
                          TransferService transferService,
                          ReconciliationService reconciliationService,
                          InvestmentService investmentService,
                          FeeService feeService,
                          @Value("${finledger.demo.username}") String username,
                          @Value("${finledger.demo.password}") String password) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.accountService = accountService;
        this.transactionService = transactionService;
        this.transferService = transferService;
        this.reconciliationService = reconciliationService;
        this.investmentService = investmentService;
        this.feeService = feeService;
        this.username = username;
        this.password = password;
    }

    // One transaction: if anything fails, nothing is half-created
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        AppUser user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            user = userRepository.save(new AppUser(username, passwordEncoder.encode(password)));
        } else {
            removeDataOf(user.getId());
        }
        Long userId = user.getId();

        seedAccountsAndReconciliation(userId);
        seedFundInvestment(userId);

        log.info("Demo data loaded for user '{}'", username);
    }

    // ---------- accounts, transfer, reconciliation ----------

    private void seedAccountsAndReconciliation(Long userId) {
        Account operating = accountService.createAccount(userId, "Operating account", "EUR");
        Account savings = accountService.createAccount(userId, "Savings account", "EUR");

        transaction(userId, operating, TransactionType.CREDIT, "25000.00");    // client payment received

        TransferRequest toSavings = new TransferRequest();
        toSavings.setFromAccountId(operating.getId());
        toSavings.setToAccountId(savings.getId());
        toSavings.setAmount(new BigDecimal("5000.00"));
        UUID transferRef = transferService.transfer(userId, toSavings);

        transaction(userId, operating, TransactionType.DEBIT, "1250.00");      // supplier invoice
        transaction(userId, operating, TransactionType.DEBIT, "320.00");       // card payment, not yet at the bank

        // The bank's view: matches 3 entries, adds a fee FinLedger doesn't know about,
        // and doesn't have the 320.00 card payment yet
        LocalDate today = LocalDate.now();
        String statement = """
                external_id,value_date,type,amount,reference
                BANK-0001,%1$s,CREDIT,25000.00,
                BANK-0002,%1$s,DEBIT,5000.00,%2$s
                BANK-0003,%1$s,DEBIT,1250.00,
                BANK-0004,%1$s,DEBIT,15.00,
                """.formatted(today, transferRef);

        reconciliationService.reconcile(userId, operating.getId(), today.minusDays(30), today,
                "demo-bank-statement.csv", new StringReader(statement));
    }

    private void transaction(Long userId, Account account, TransactionType type, String amount) {
        CreateTransactionRequest request = new CreateTransactionRequest();
        request.setType(type);
        request.setAmount(new BigDecimal(amount));
        transactionService.createTransaction(userId, account.getId(), request);
    }

    // ---------- fund investment (same history as the tests and the Excel workbook) ----------

    private void seedFundInvestment(Long userId) {
        Long id = investmentService.create(userId, new CreateInvestmentRequest(
                "Example Buyout Fund IV", "EUR", new BigDecimal("2000000"))).id();

        flow(userId, id, "2020-01-15", FundCashFlowType.CONTRIBUTION, "1000000", "CALL-001");
        flow(userId, id, "2020-07-01", FundCashFlowType.CONTRIBUTION, "500000", "CALL-002");
        flow(userId, id, "2021-06-30", FundCashFlowType.DISTRIBUTION, "300000", "DIST-001");
        valuation(userId, id, "2021-12-31", "1600000");
        flow(userId, id, "2022-03-31", FundCashFlowType.DISTRIBUTION, "200000", "DIST-002");
        valuation(userId, id, "2022-06-30", "1550000");

        feeService.setTerms(userId, id, new SetFeeTermsRequest(
                LocalDate.parse("2020-01-15"), LocalDate.parse("2024-12-31"),
                new BigDecimal("0.02"), new BigDecimal("0.015"),
                new BigDecimal("0.08"), new BigDecimal("0.20"), new BigDecimal("1.00")));
    }

    private void flow(Long userId, Long id, String date, FundCashFlowType type, String amount, String ref) {
        investmentService.addCashFlow(userId, id,
                new CreateCashFlowRequest(LocalDate.parse(date), type, new BigDecimal(amount), ref));
    }

    private void valuation(Long userId, Long id, String date, String nav) {
        investmentService.addValuation(userId, id,
                new CreateValuationRequest(LocalDate.parse(date), new BigDecimal(nav)));
    }

    // ---------- reset ----------

    /** Deletes everything the demo user owns, children first. Never touches other users. */
    private void removeDataOf(Long userId) {
        jdbcTemplate.update("""
                DELETE FROM reconciliation_items
                 WHERE run_id IN (SELECT id FROM reconciliation_runs WHERE user_id = ?)""", userId);
        jdbcTemplate.update("DELETE FROM reconciliation_runs WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM idempotency_keys WHERE user_id = ?", userId);
        jdbcTemplate.update("""
                DELETE FROM transactions
                 WHERE account_id IN (SELECT id FROM accounts WHERE user_id = ?)""", userId);
        jdbcTemplate.update("DELETE FROM accounts WHERE user_id = ?", userId);

        String investments = "SELECT id FROM fund_investments WHERE user_id = ?";
        jdbcTemplate.update("DELETE FROM investment_fee_terms WHERE investment_id IN (" + investments + ")", userId);
        jdbcTemplate.update("DELETE FROM investment_valuations WHERE investment_id IN (" + investments + ")", userId);
        jdbcTemplate.update("DELETE FROM investment_cash_flows WHERE investment_id IN (" + investments + ")", userId);
        jdbcTemplate.update("DELETE FROM fund_investments WHERE user_id = ?", userId);
    }
}