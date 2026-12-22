package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.entity.Transaction;
import com.pkonto.finledger.enums.TransactionType;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.ReconciliationRunRepository;
import com.pkonto.finledger.repository.TransactionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static com.pkonto.finledger.TestUsers.as;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReconciliationIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();
    private static final String FROM = TODAY.minusDays(10).toString();
    private static final String TO = TODAY.plusDays(10).toString();

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AppUserRepository userRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private ReconciliationRunRepository runRepository;

    private AppUser alice;
    private Account account;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbcTemplate);
        alice = TestUsers.create(userRepository, "alice");
        account = accountRepository.save(
                new Account(alice.getId(), "Alice main", new BigDecimal("0.00"), "EUR"));
    }

    // ---------- helpers ----------

    private Transaction ledger(TransactionType type, String amount, UUID reference) {
        return transactionRepository.save(
                new Transaction(new BigDecimal(amount), type, account, reference));
    }

    private ResultActions upload(AppUser user, Long accountId, String csv, String from, String to)
            throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "statement.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        MockMultipartHttpServletRequestBuilder request =
                multipart("/api/accounts/{id}/reconciliations", accountId);
        request.file(file);
        request.with(as(user));
        if (from != null) request.param("from", from);
        if (to != null) request.param("to", to);

        return mockMvc.perform(request);
    }

    private ResultActions upload(String csv) throws Exception {
        return upload(alice, account.getId(), csv, FROM, TO);
    }

    private static BigDecimal decimal(String json, String path) {
        Object value = JsonPath.read(json, path);
        return new BigDecimal(value.toString());
    }

    // ---------- happy paths ----------

    @Test
    void matchingStatementReconcilesCleanly() throws Exception {
        UUID transferRef = UUID.randomUUID();
        ledger(TransactionType.CREDIT, "1000.00", null);
        ledger(TransactionType.DEBIT, "300.00", transferRef);

        String csv = """
                external_id,value_date,type,amount,reference
                CUST-1,%s,CREDIT,1000.00,
                CUST-2,%s,DEBIT,300.00,%s
                """.formatted(TODAY, TODAY.plusDays(1), transferRef);

        upload(csv)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clean").value(true))
                .andExpect(jsonPath("$.matched").value(2))
                .andExpect(jsonPath("$.statementLineCount").value(2))
                .andExpect(jsonPath("$.ledgerEntryCount").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.fileName").value("statement.csv"));
    }

    @Test
    void breaksAreReportedFirstWithCorrectTotals() throws Exception {
        UUID transferRef = UUID.randomUUID();
        ledger(TransactionType.CREDIT, "1000.00", null);          // on the statement: matches
        ledger(TransactionType.DEBIT, "290.00", transferRef);     // statement says 300: mismatch
        ledger(TransactionType.DEBIT, "50.00", null);             // not on the statement

        String csv = """
                external_id,value_date,type,amount,reference
                CUST-1,%s,CREDIT,1000.00,
                CUST-2,%s,DEBIT,300.00,%s
                CUST-3,%s,DEBIT,15.00,
                """.formatted(TODAY, TODAY, transferRef, TODAY);   // CUST-3: bank fee FinLedger doesn't know

        String json = upload(csv)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clean").value(false))
                .andExpect(jsonPath("$.matched").value(1))
                .andExpect(jsonPath("$.amountMismatches").value(1))
                .andExpect(jsonPath("$.missingInLedger").value(1))
                .andExpect(jsonPath("$.missingInStatement").value(1))
                // breaks first, in a fixed order, then matches
                .andExpect(jsonPath("$.items[0].status").value("AMOUNT_MISMATCH"))
                .andExpect(jsonPath("$.items[1].status").value("MISSING_IN_LEDGER"))
                .andExpect(jsonPath("$.items[1].statementExternalId").value("CUST-3"))
                .andExpect(jsonPath("$.items[2].status").value("MISSING_IN_STATEMENT"))
                .andExpect(jsonPath("$.items[3].status").value("MATCHED"))
                .andReturn().getResponse().getContentAsString();

        // Statement: +1000 - 300 - 15 = 685. Ledger: +1000 - 290 - 50 = 660.
        assertEquals(0, decimal(json, "$.statementNet").compareTo(new BigDecimal("685.00")));
        assertEquals(0, decimal(json, "$.ledgerNet").compareTo(new BigDecimal("660.00")));
        assertEquals(0, decimal(json, "$.netDifference").compareTo(new BigDecimal("25.00")));
        assertEquals(0, decimal(json, "$.items[0].difference").compareTo(new BigDecimal("10.00")));
    }

    @Test
    void ledgerEntriesOutsideThePeriodAreIgnored() throws Exception {
        Transaction old = ledger(TransactionType.CREDIT, "40.00", null);
        jdbcTemplate.update("update transactions set created_at = ? where id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(40)), old.getId());

        upload("external_id,value_date,type,amount\n")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ledgerEntryCount").value(0))
                .andExpect(jsonPath("$.clean").value(true));
    }

    @Test
    void runsAreSavedAndCanBeListedAndFetched() throws Exception {
        ledger(TransactionType.CREDIT, "1000.00", null);
        String csv = """
                external_id,value_date,type,amount
                CUST-1,%s,CREDIT,1000.00
                """.formatted(TODAY);

        String json = upload(csv).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number runId = JsonPath.read(json, "$.id");

        mockMvc.perform(get("/api/accounts/{id}/reconciliations", account.getId()).with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].clean").value(true))
                .andExpect(jsonPath("$[0].matched").value(1));

        mockMvc.perform(get("/api/accounts/{id}/reconciliations/{runId}", account.getId(), runId)
                        .with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].statementExternalId").value("CUST-1"));
    }

    // ---------- invalid input ----------

    @Test
    void invalidFileReturnsEveryErrorAndSavesNothing() throws Exception {
        String csv = """
                external_id,value_date,type,amount
                CUST-1,not-a-date,CREDIT,10.00
                CUST-2,%s,REFUND,abc
                """.formatted(TODAY);

        upload(csv)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Statement file is invalid"))
                .andExpect(jsonPath("$.details.length()").value(3))
                .andExpect(jsonPath("$.details[0]").value(
                        "line 2: value_date 'not-a-date' is not a valid date (expected YYYY-MM-DD)"));

        assertEquals(0, runRepository.count());
    }

    @Test
    void statementLinesOutsideThePeriodAreRejected() throws Exception {
        String csv = """
                external_id,value_date,type,amount
                CUST-1,%s,CREDIT,10.00
                """.formatted(TODAY.minusDays(30));

        String json = upload(csv)
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();

        String detail = JsonPath.read(json, "$.details[0]");
        assertTrue(detail.contains("is outside the period"), detail);
        assertEquals(0, runRepository.count());
    }

    @Test
    void missingOrInvalidParametersAreRejected() throws Exception {
        String csv = "external_id,value_date,type,amount\n";

        upload(alice, account.getId(), csv, null, TO)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required parameter 'from'"));

        upload(alice, account.getId(), csv, TO, FROM)   // 'to' before 'from'
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'to' must be on or after 'from'"));

        upload(alice, account.getId(), csv, "yesterday", TO)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'from'"));

        mockMvc.perform(multipart("/api/accounts/{id}/reconciliations", account.getId())
                        .param("from", FROM).param("to", TO).with(as(alice)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required file 'file'"));
    }

    // ---------- ownership ----------

    @Test
    void otherUsersCannotReconcileOrSeeRuns() throws Exception {
        AppUser bob = TestUsers.create(userRepository, "bob");
        String csv = "external_id,value_date,type,amount\n";

        String json = upload(csv).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Number runId = JsonPath.read(json, "$.id");

        upload(bob, account.getId(), csv, FROM, TO)
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/accounts/{id}/reconciliations", account.getId()).with(as(bob)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/accounts/{id}/reconciliations/{runId}", account.getId(), runId)
                        .with(as(bob)))
                .andExpect(status().isNotFound());

        assertEquals(1, runRepository.count());   // only Alice's run exists
    }
}