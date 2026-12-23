package com.pkonto.finledger.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtSecretGuardTest {

    private static final String DEV_SECRET = "local-dev-only-secret-change-me-0123456789";
    private static final String REAL_SECRET = "a-long-random-production-secret-0123456789abcdef";

    @Test
    void devSecretIsAllowedOutsideProduction() {
        assertNotNull(SecurityConfig.signingKey(DEV_SECRET, false));
    }

    @Test
    void devSecretIsRefusedInProduction() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> SecurityConfig.signingKey(DEV_SECRET, true));
        assertTrue(e.getMessage().contains("Set JWT_SECRET"));
    }

    @Test
    void realSecretIsAcceptedInProduction() {
        assertNotNull(SecurityConfig.signingKey(REAL_SECRET, true));
    }

    @Test
    void shortSecretsAreRefusedEverywhere() {
        assertThrows(IllegalStateException.class, () -> SecurityConfig.signingKey("too-short", false));
        assertThrows(IllegalStateException.class, () -> SecurityConfig.signingKey("too-short", true));
    }
}