package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.repository.AppUserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.pkonto.finledger.TestUsers.as;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FeeIntegrationTest {

    // 2% on commitment until end-2023, then 1.5% on net invested; 8% hurdle, 20% carry, full catch-up
    private static final String STANDARD_TERMS = """
            {
              "feeStartDate": "2020-01-01",
              "investmentPeriodEnd": "2023-12-31",
              "investmentPeriodRate": 0.02,
              "postInvestmentPeriodRate": 0.015,
              "hurdleRate": 0.08,
              "carryRate": 0.20,
              "catchUpRate": 1.00
            }
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private AppUserRepository userRepository;

    private AppUser alice;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbcTemplate);
        alice = TestUsers.create(userRepository, "alice");
    }

    // ---------- helpers ----------

    private ResultActions send(AppUser user, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               String body) throws Exception {
        request.with(as(user));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private long createInvestment(String commitment) throws Exception {
        String json = send(alice, post("/api/investments"), """
                { "fundName": "Example Buyout Fund IV", "currency": "EUR", "commitment": %s }
                """.formatted(commitment))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void addFlow(long id, String date, String type, String amount) throws Exception {
        send(alice, post("/api/investments/{id}/cash-flows", id), """
                { "date": "%s", "type": "%s", "amount": %s }
                """.formatted(date, type, amount))
                .andExpect(status().isCreated());
    }

    private void addValuation(long id, String date, String nav) throws Exception {
        send(alice, post("/api/investments/{id}/valuations", id), """
                { "date": "%s", "nav": %s }
                """.formatted(date, nav))
                .andExpect(status().isCreated());
    }

    private void setTerms(long id, String terms) throws Exception {
        send(alice, put("/api/investments/{id}/fee-terms", id), terms)
                .andExpect(status().isOk());
    }

    private String getJson(String url, Object... vars) throws Exception {
        return send(alice, get(url, vars), null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static void assertDecimal(String expected, String json, String path) {
        Object value = JsonPath.read(json, path);
        assertNotNull(value, path + " was null");
        assertEquals(0, new BigDecimal(expected).compareTo(new BigDecimal(value.toString())),
                () -> path + ": expected " + expected + " but was " + value);
    }

    // ---------- terms ----------

    @Test
    void feeTermsCanBeSetReadAndReplaced() throws Exception {
        long id = createInvestment("10000000");
        setTerms(id, STANDARD_TERMS);

        String json = getJson("/api/investments/{id}/fee-terms", id);
        assertEquals("2023-12-31", JsonPath.read(json, "$.investmentPeriodEnd"));
        assertDecimal("0.02", json, "$.investmentPeriodRate");
        assertDecimal("0.20", json, "$.carryRate");

        // PUT again replaces, it doesn't add a second set
        setTerms(id, STANDARD_TERMS.replace("\"carryRate\": 0.20", "\"carryRate\": 0.15"));
        assertDecimal("0.15", getJson("/api/investments/{id}/fee-terms", id), "$.carryRate");
    }

    // ---------- management fee ----------

    @Test
    void managementFeeScheduleMatchesTheWorkedExample() throws Exception {
        long id = createInvestment("10000000");
        addFlow(id, "2020-01-01", "CONTRIBUTION", "4000000");
        addFlow(id, "2021-07-01", "CONTRIBUTION", "4000000");
        addFlow(id, "2024-06-30", "DISTRIBUTION", "3000000");
        setTerms(id, STANDARD_TERMS);

        String json = getJson("/api/investments/{id}/fees?from=2023-10-01&to=2024-12-31", id);

        assertEquals(5, (int) JsonPath.read(json, "$.periods.length()"));
        assertDecimal("50410.96", json, "$.periods[0].amount");   // Q4 2023: 2% on 10m commitment
        assertDecimal("29917.81", json, "$.periods[1].amount");   // Q1 2024: 1.5% on 8m invested
        assertDecimal("29794.52", json, "$.periods[2].amount");   // Q2 2024: distribution on 30 June
        assertDecimal("147931.51", json, "$.total");
        assertEquals("EUR", JsonPath.read(json, "$.currency"));
    }

    // ---------- waterfall ----------

    @Test
    void realisedWaterfallGivesTheGpExactlyItsCarryShare() throws Exception {
        long id = createInvestment("1000000");
        addFlow(id, "2020-01-01", "CONTRIBUTION", "1000000");
        addFlow(id, "2024-12-31", "DISTRIBUTION", "2000000");
        setTerms(id, STANDARD_TERMS);

        String json = getJson("/api/investments/{id}/waterfall?asOf=2025-01-01", id);

        assertEquals("REALISED", JsonPath.read(json, "$.basis"));
        assertNull(JsonPath.read(json, "$.nav"));
        assertDecimal("469947.83", json, "$.preferredReturn");
        assertEquals("GP_CATCH_UP", JsonPath.read(json, "$.tiers[2].tier"));
        assertDecimal("117486.96", json, "$.tiers[2].gpAmount");
        assertDecimal("200000.00", json, "$.gpCarry");
        assertDecimal("1800000.00", json, "$.lpTotal");
        assertDecimal("0.2000", json, "$.effectiveCarryRate");
    }

    @Test
    void accruedCarryIncludesNavButRealisedCarryDoesNot() throws Exception {
        long id = createInvestment("1000000");
        addFlow(id, "2020-01-01", "CONTRIBUTION", "1000000");
        addFlow(id, "2024-06-30", "DISTRIBUTION", "1200000");
        addValuation(id, "2024-12-31", "800000");
        setTerms(id, STANDARD_TERMS);

        // Realised: 1.2m paid out, still below capital + 8% hurdle, so no carry yet
        String realised = getJson("/api/investments/{id}/waterfall?asOf=2025-01-01&basis=REALISED", id);
        assertDecimal("1200000", realised, "$.distributable");
        assertDecimal("0", realised, "$.gpCarry");

        // As if liquidated at NAV: 1.2m + 0.8m = 2m, so the GP would be owed exactly 20% of the 1m profit
        String accrued = getJson(
                "/api/investments/{id}/waterfall?asOf=2025-01-01&basis=HYPOTHETICAL_LIQUIDATION", id);
        assertEquals("HYPOTHETICAL_LIQUIDATION", JsonPath.read(accrued, "$.basis"));
        assertDecimal("800000", accrued, "$.nav");
        assertDecimal("2000000", accrued, "$.distributable");
        assertDecimal("200000.00", accrued, "$.gpCarry");
        assertDecimal("0.2000", accrued, "$.effectiveCarryRate");
    }

    // ---------- errors ----------

    @Test
    void feesAndWaterfallNeedTermsFirst() throws Exception {
        long id = createInvestment("1000000");

        send(alice, get("/api/investments/{id}/fees?from=2024-01-01&to=2024-03-31", id), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("No fee terms have been set for this investment"));

        send(alice, get("/api/investments/{id}/waterfall", id), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidTermsAreRejected() throws Exception {
        long id = createInvestment("1000000");

        // Cross-field rule from FeeTerms: catch-up must exceed carry
        send(alice, put("/api/investments/{id}/fee-terms", id),
                STANDARD_TERMS.replace("\"catchUpRate\": 1.00", "\"catchUpRate\": 0.10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("catchUpRate must be 0 (no catch-up) or greater than carryRate"));

        // Field rule: a rate can't exceed 100%
        send(alice, put("/api/investments/{id}/fee-terms", id),
                STANDARD_TERMS.replace("\"carryRate\": 0.20", "\"carryRate\": 1.5"))
                .andExpect(status().isBadRequest());

        // Investment period can't end before fees start
        send(alice, put("/api/investments/{id}/fee-terms", id),
                STANDARD_TERMS.replace("2023-12-31", "2019-06-30"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidQueriesAreRejected() throws Exception {
        long id = createInvestment("1000000");
        setTerms(id, STANDARD_TERMS);
        String tomorrow = LocalDate.now().plusDays(1).toString();

        send(alice, get("/api/investments/{id}/fees?from=2024-03-31&to=2024-01-01", id), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'to' must be on or after 'from'"));

        send(alice, get("/api/investments/{id}/fees?from=2000-01-01&to=2030-12-31", id), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The range may be at most 20 years"));

        send(alice, get("/api/investments/{id}/waterfall?basis=MAGIC", id), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'basis'"));

        send(alice, get("/api/investments/{id}/waterfall?asOf=" + tomorrow, id), null)
                .andExpect(status().isBadRequest());
    }

    @Test
    void otherUsersCannotSeeOrSetTerms() throws Exception {
        AppUser bob = TestUsers.create(userRepository, "bob");
        long id = createInvestment("1000000");
        setTerms(id, STANDARD_TERMS);

        send(bob, put("/api/investments/{id}/fee-terms", id),
                STANDARD_TERMS.replace("\"carryRate\": 0.20", "\"carryRate\": 0.50"))
                .andExpect(status().isNotFound());

        send(bob, get("/api/investments/{id}/fees?from=2024-01-01&to=2024-03-31", id), null)
                .andExpect(status().isNotFound());

        send(bob, get("/api/investments/{id}/waterfall", id), null)
                .andExpect(status().isNotFound());

        // Alice's terms are unchanged by Bob's attempt
        assertDecimal("0.20", getJson("/api/investments/{id}/fee-terms", id), "$.carryRate");
    }
}