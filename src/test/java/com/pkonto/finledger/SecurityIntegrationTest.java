package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.pkonto.finledger.entity.Account;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;
import com.pkonto.finledger.repository.TransactionRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired private AppUserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private AppUser alice;
    private AppUser bob;
    private Account alicesAccount;
    private Account bobsAccount;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbcTemplate);
        alice = TestUsers.create(userRepository, "alice");
        bob = TestUsers.create(userRepository, "bob");
        alicesAccount = accountRepository.save(
                new Account(alice.getId(), "Alice main", new BigDecimal("1000.00"), "EUR"));
        bobsAccount = accountRepository.save(
                new Account(bob.getId(), "Bob main", new BigDecimal("500.00"), "EUR"));
    }

    // ---------- token helpers ----------

    private String token(AppUser user, Instant issuedAt, Instant expiresAt, String issuer, JwtEncoder encoder) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.getUsername())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("uid", user.getId())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private String bearer(AppUser user) {
        Instant now = Instant.now();
        return "Bearer " + token(user, now, now.plusSeconds(600), "finledger", jwtEncoder);
    }

    private BigDecimal balance(Account account) {
        return accountRepository.findById(account.getId()).orElseThrow().getBalance();
    }

    private String transferBody(Account from, Account to, String amount) {
        return """
                { "fromAccountId": %d, "toAccountId": %d, "amount": %s }
                """.formatted(from.getId(), to.getId(), amount);
    }

    // ---------- authentication ----------

    @Test
    void requestWithoutTokenIsUnauthorizedWithJsonError() throws Exception {
        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void malformedTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsUnauthorized() throws Exception {
        // Expired an hour ago: well past the 60-second clock-skew allowance
        Instant now = Instant.now();
        String expired = token(alice, now.minusSeconds(7200), now.minusSeconds(3600), "finledger", jwtEncoder);

        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherSecretIsUnauthorized() throws Exception {
        byte[] otherSecret = "a-completely-different-secret-0123456789abcdef"
                .getBytes(StandardCharsets.UTF_8);
        JwtEncoder forger = new NimbusJwtEncoder(
                new ImmutableSecret<>(new SecretKeySpec(otherSecret, "HmacSHA256")));

        Instant now = Instant.now();
        String forged = token(alice, now, now.plusSeconds(600), "finledger", forger);

        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFromAnotherIssuerIsUnauthorized() throws Exception {
        Instant now = Instant.now();
        String wrongIssuer = token(alice, now, now.plusSeconds(600), "some-other-service", jwtEncoder);

        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongIssuer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authAndApiDocsEndpointsAreOpen() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());

        // Reaches the login logic (its own 401 message), not blocked by the security filter
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "username": "nobody", "password": "whatever-password" }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void fullRegisterLoginAndUseTokenFlow() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "username": "carol", "password": "correct-horse-battery" }
                                """))
                .andExpect(status().isCreated());

        String loginJson = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "username": "carol", "password": "correct-horse-battery" }
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String token = JsonPath.read(loginJson, "$.accessToken");

        // A brand-new user has no accounts, and in particular can't see Alice's or Bob's
        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- authorization: whose data is it? ----------

    @Test
    void usersOnlySeeTheirOwnAccounts() throws Exception {
        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].owner").value("Alice main"));
    }

    @Test
    void someoneElsesAccountLooksExactlyLikeAMissingOne() throws Exception {
        mockMvc.perform(get("/api/accounts/{id}", bobsAccount.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found"));

        mockMvc.perform(get("/api/accounts/{id}", 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found"));
    }

    @Test
    void cannotCreditOrDebitSomeoneElsesAccount() throws Exception {
        mockMvc.perform(post("/api/accounts/{id}/transactions", bobsAccount.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "amount": 100.00, "type": "DEBIT" }
                                """))
                .andExpect(status().isNotFound());

        assertEquals(0, balance(bobsAccount).compareTo(new BigDecimal("500.00")));
        assertEquals(0, transactionRepository.count());
    }

    @Test
    void cannotReadSomeoneElsesHistory() throws Exception {
        mockMvc.perform(get("/api/accounts/{id}/transactions", bobsAccount.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice)))
                .andExpect(status().isNotFound());
    }

    @Test
    void cannotTransferFromSomeoneElsesAccount() throws Exception {
        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobsAccount, alicesAccount, "100.00")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Source account not found"));

        assertEquals(0, balance(bobsAccount).compareTo(new BigDecimal("500.00")));
        assertEquals(0, balance(alicesAccount).compareTo(new BigDecimal("1000.00")));
        assertEquals(0, transactionRepository.count());
    }

    @Test
    void canSendMoneyToSomeoneElsesAccount() throws Exception {
        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(alicesAccount, bobsAccount, "100.00")))
                .andExpect(status().isCreated());

        assertEquals(0, balance(alicesAccount).compareTo(new BigDecimal("900.00")));
        assertEquals(0, balance(bobsAccount).compareTo(new BigDecimal("600.00")));
    }

    @Test
    void onlyTheSenderCanReverseATransfer() throws Exception {
        String response = mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(alicesAccount, bobsAccount, "100.00")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String ref = JsonPath.read(response, "$.transferReferenceId");

        // The receiver can't pull the money back to the sender, or learn anything about it
        mockMvc.perform(post("/api/transfers/{ref}/reversal", ref)
                        .header(HttpHeaders.AUTHORIZATION, bearer(bob)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Transfer not found"));

        mockMvc.perform(post("/api/transfers/{ref}/reversal", ref)
                        .header(HttpHeaders.AUTHORIZATION, bearer(alice)))
                .andExpect(status().isCreated());

        assertEquals(0, balance(alicesAccount).compareTo(new BigDecimal("1000.00")));
        assertEquals(0, balance(bobsAccount).compareTo(new BigDecimal("500.00")));
    }
}