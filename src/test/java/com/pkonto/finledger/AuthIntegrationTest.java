package com.pkonto.finledger;

import com.jayway.jsonpath.JsonPath;
import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.repository.AppUserRepository;
import com.pkonto.finledger.repository.AccountRepository;
import com.pkonto.finledger.repository.TransactionRepository;
import com.pkonto.finledger.repository.IdempotencyKeyRepository;



import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AppUserRepository userRepository;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;

    @BeforeEach
    void cleanUsers() {
        // Children first: keys, transactions and accounts reference users
        idempotencyKeyRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        userRepository.deleteAll();
    }

    private ResultActions register(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "username": "%s", "password": "%s" }
                        """.formatted(username, password)));
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "username": "%s", "password": "%s" }
                        """.formatted(username, password)));
    }

    @Test
    void registerStoresHashedPassword() throws Exception {
        register("alice", "correct-horse-battery").andExpect(status().isCreated());

        AppUser alice = userRepository.findByUsername("alice").orElseThrow();
        assertNotEquals("correct-horse-battery", alice.getPasswordHash());
        assertTrue(alice.getPasswordHash().startsWith("$2"));   // BCrypt prefix
    }

    @Test
    void duplicateUsernameIsRejected() throws Exception {
        register("alice", "correct-horse-battery").andExpect(status().isCreated());
        register("alice", "another-password-123").andExpect(status().isConflict());
    }

    @Test
    void weakOrInvalidInputIsRejected() throws Exception {
        register("alice", "short").andExpect(status().isBadRequest());
        register("a", "correct-horse-battery").andExpect(status().isBadRequest());
        register("bad name!", "correct-horse-battery").andExpect(status().isBadRequest());
    }

    @Test
    void loginReturnsValidSignedToken() throws Exception {
        register("alice", "correct-horse-battery").andExpect(status().isCreated());

        String json = login("alice", "correct-horse-battery")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(3600))
                .andReturn().getResponse().getContentAsString();

        String token = JsonPath.read(json, "$.accessToken");
        Jwt jwt = jwtDecoder.decode(token);   // throws if signature or expiry is invalid

        assertEquals("alice", jwt.getSubject());
        assertEquals("finledger", jwt.getClaimAsString("iss"));
        assertNotNull(jwt.getClaim("uid"));
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameAnswer() throws Exception {
        register("alice", "correct-horse-battery").andExpect(status().isCreated());

        login("alice", "wrong-password-123")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));

        login("nobody", "whatever-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }
}