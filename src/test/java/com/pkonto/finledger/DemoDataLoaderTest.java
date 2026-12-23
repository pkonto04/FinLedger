package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.demo.DemoDataLoader;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "demo"})
class DemoDataLoaderTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private DemoDataLoader demoDataLoader;

    @BeforeEach
    void reseed() {
        // Other test classes wipe the database, so seed again before each test.
        // This also exercises the reset path when the demo user already exists.
        demoDataLoader.run(null);
    }

    private String bearer() throws Exception {
        String json = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "username": "demo", "password": "finledger-demo" }
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(json, "$.accessToken");
    }

    private String getJson(String url, Object... vars) throws Exception {
        return mockMvc.perform(get(url, vars).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static long id(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }

    @Test
    void demoUserCanLogInAndSeeTheirAccounts() throws Exception {
        String accounts = getJson("/api/accounts");

        assertEquals(2, (int) JsonPath.read(accounts, "$.length()"));
        assertEquals("Operating account", JsonPath.read(accounts, "$[0].owner"));
        // 25,000 in, 5,000 to savings, 1,250 and 320 out
        assertEquals(0, new BigDecimal("18430.00")
                .compareTo(new BigDecimal(JsonPath.read(accounts, "$[0].balance").toString())));
    }

    @Test
    void demoReconciliationShowsMatchesAndBreaks() throws Exception {
        long operatingId = id(getJson("/api/accounts"), "$[0].id");

        String runs = getJson("/api/accounts/{id}/reconciliations", operatingId);

        assertEquals(1, (int) JsonPath.read(runs, "$.length()"));
        assertEquals(3, (int) JsonPath.read(runs, "$[0].matched"));
        assertEquals(1, (int) JsonPath.read(runs, "$[0].missingInLedger"));      // the 15.00 bank fee
        assertEquals(1, (int) JsonPath.read(runs, "$[0].missingInStatement"));   // the 320.00 card payment
    }

    @Test
    void demoFundHasTheKnownPerformance() throws Exception {
        long fundId = id(getJson("/api/investments"), "$[0].id");

        String performance = getJson("/api/investments/{id}/performance?asOf=2022-06-30", fundId);

        assertEquals(0, new BigDecimal("1.3667")
                .compareTo(new BigDecimal(JsonPath.read(performance, "$.tvpi").toString())));
        assertEquals(0, new BigDecimal("0.158151")
                .compareTo(new BigDecimal(JsonPath.read(performance, "$.irr").toString())));
    }

    @Test
    void reseedingResetsInsteadOfDuplicating() throws Exception {
        demoDataLoader.run(null);   // a second start

        assertEquals(2, (int) JsonPath.read(getJson("/api/accounts"), "$.length()"));
        assertEquals(1, (int) JsonPath.read(getJson("/api/investments"), "$.length()"));
    }
}