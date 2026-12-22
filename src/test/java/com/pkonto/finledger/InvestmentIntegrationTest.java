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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InvestmentIntegrationTest {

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

    private ResultActions postJson(AppUser user, String url, String body, Object... vars) throws Exception {
        return mockMvc.perform(post(url, vars)
                .with(as(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private long createInvestment(AppUser user, String commitment) throws Exception {
        String json = postJson(user, "/api/investments", """
                { "fundName": "Example Buyout Fund IV", "currency": "EUR", "commitment": %s }
                """.formatted(commitment))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void addFlow(long id, String date, String type, String amount) throws Exception {
        postJson(alice, "/api/investments/{id}/cash-flows", """
                { "date": "%s", "type": "%s", "amount": %s }
                """.formatted(date, type, amount), id)
                .andExpect(status().isCreated());
    }

    private void addValuation(long id, String date, String nav) throws Exception {
        postJson(alice, "/api/investments/{id}/valuations", """
                { "date": "%s", "nav": %s }
                """.formatted(date, nav), id)
                .andExpect(status().isCreated());
    }

    // The fund from PerformanceCalculatorTest, entered through the API
    private long fundWithHistory() throws Exception {
        long id = createInvestment(alice, "2000000");
        addFlow(id, "2020-01-15", "CONTRIBUTION", "1000000");
        addFlow(id, "2020-07-01", "CONTRIBUTION", "500000");
        addFlow(id, "2021-06-30", "DISTRIBUTION", "300000");
        addValuation(id, "2021-12-31", "1600000");
        addFlow(id, "2022-03-31", "DISTRIBUTION", "200000");
        addValuation(id, "2022-06-30", "1550000");
        return id;
    }

    private String performance(long id, String asOf) throws Exception {
        var request = get("/api/investments/{id}/performance", id).with(as(alice));
        if (asOf != null) {
            request.param("asOf", asOf);
        }
        return mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static void assertDecimal(String expected, String json, String path) {
        Object value = JsonPath.read(json, path);
        assertNotNull(value, path + " was null");
        assertEquals(0, new BigDecimal(expected).compareTo(new BigDecimal(value.toString())),
                () -> path + ": expected " + expected + " but was " + value);
    }

    // ---------- tests ----------

    @Test
    void createAndListInvestments() throws Exception {
        createInvestment(alice, "2000000");

        mockMvc.perform(get("/api/investments").with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fundName").value("Example Buyout Fund IV"))
                .andExpect(jsonPath("$[0].currency").value("EUR"));
    }

    @Test
    void performanceMatchesTheIndependentlyCalculatedValues() throws Exception {
        long id = fundWithHistory();

        String json = performance(id, "2022-06-30");

        assertDecimal("2000000", json, "$.commitment");
        assertDecimal("1500000", json, "$.paidIn");
        assertDecimal("500000", json, "$.unfunded");
        assertDecimal("500000", json, "$.distributed");
        assertDecimal("1550000", json, "$.nav");
        assertEquals("VALUATION", JsonPath.read(json, "$.navBasis"));
        assertDecimal("2050000", json, "$.totalValue");
        assertDecimal("0.3333", json, "$.dpi");
        assertDecimal("1.0333", json, "$.rvpi");
        assertDecimal("1.3667", json, "$.tvpi");
        assertDecimal("0.158151", json, "$.irr");   // 15.82%, same as Excel's XIRR
        assertDecimal("0.437061", json, "$.twr");
    }

    @Test
    void performanceAsOfAPastDateRollsNavForward() throws Exception {
        long id = fundWithHistory();

        String json = performance(id, "2022-04-30");

        assertDecimal("1400000", json, "$.nav");
        assertEquals("ROLLED_FORWARD", JsonPath.read(json, "$.navBasis"));
        assertEquals("2021-12-31", JsonPath.read(json, "$.lastValuationDate"));
        assertDecimal("1.2667", json, "$.tvpi");
        assertDecimal("0.125856", json, "$.irr");
    }

    @Test
    void performanceDefaultsToToday() throws Exception {
        long id = fundWithHistory();

        String json = performance(id, null);

        assertEquals(LocalDate.now().toString(), JsonPath.read(json, "$.asOf"));
        assertDecimal("1.3667", json, "$.tvpi");   // no events since the last valuation
    }

    @Test
    void anInvestmentWithNoActivityHasNoMultiples() throws Exception {
        long id = createInvestment(alice, "1000000");

        String json = performance(id, null);

        assertDecimal("0", json, "$.paidIn");
        assertDecimal("1000000", json, "$.unfunded");
        assertNull(JsonPath.read(json, "$.tvpi"));
        assertNull(JsonPath.read(json, "$.irr"));
    }

    @Test
    void cashFlowsAndValuationsAreListedInDateOrder() throws Exception {
        long id = createInvestment(alice, "2000000");
        addFlow(id, "2021-06-30", "DISTRIBUTION", "300000");
        addFlow(id, "2020-01-15", "CONTRIBUTION", "1000000");
        addValuation(id, "2022-06-30", "1550000");
        addValuation(id, "2021-12-31", "1600000");

        mockMvc.perform(get("/api/investments/{id}/cash-flows", id).with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].date").value("2020-01-15"))
                .andExpect(jsonPath("$[1].date").value("2021-06-30"));

        mockMvc.perform(get("/api/investments/{id}/valuations", id).with(as(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].date").value("2021-12-31"))
                .andExpect(jsonPath("$[1].date").value("2022-06-30"));
    }

    @Test
    void secondValuationForTheSameDateIsRejected() throws Exception {
        long id = createInvestment(alice, "2000000");
        addValuation(id, "2021-12-31", "1600000");

        postJson(alice, "/api/investments/{id}/valuations", """
                { "date": "2021-12-31", "nav": 1650000 }
                """, id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A valuation for 2021-12-31 already exists"));
    }

    @Test
    void invalidInputIsRejected() throws Exception {
        long id = createInvestment(alice, "2000000");
        String tomorrow = LocalDate.now().plusDays(1).toString();

        postJson(alice, "/api/investments/{id}/cash-flows", """
                { "date": "%s", "type": "CONTRIBUTION", "amount": 100 }
                """.formatted(tomorrow), id)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Date " + tomorrow + " is in the future"));

        postJson(alice, "/api/investments/{id}/cash-flows", """
                { "date": "2021-01-01", "type": "CONTRIBUTION", "amount": 0 }
                """, id)
                .andExpect(status().isBadRequest());

        postJson(alice, "/api/investments/{id}/cash-flows", """
                { "date": "2021-01-01", "type": "REFUND", "amount": 100 }
                """, id)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));

        postJson(alice, "/api/investments", """
                { "fundName": "Fund", "currency": "eur", "commitment": 1000 }
                """)
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/investments/{id}/performance", id)
                        .with(as(alice))
                        .param("asOf", tomorrow))
                .andExpect(status().isBadRequest());
    }

    @Test
    void otherUsersCannotSeeOrChangeAnInvestment() throws Exception {
        AppUser bob = TestUsers.create(userRepository, "bob");
        long id = fundWithHistory();

        mockMvc.perform(get("/api/investments").with(as(bob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/investments/{id}", id).with(as(bob)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Investment not found"));

        mockMvc.perform(get("/api/investments/{id}/performance", id).with(as(bob)))
                .andExpect(status().isNotFound());

        postJson(bob, "/api/investments/{id}/cash-flows", """
                { "date": "2021-01-01", "type": "DISTRIBUTION", "amount": 999999 }
                """, id)
                .andExpect(status().isNotFound());

        // Alice's numbers are untouched by Bob's attempt
        assertDecimal("500000", performance(id, "2022-06-30"), "$.distributed");
    }
}