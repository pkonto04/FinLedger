package com.pkonto.finledger;

import com.pkonto.finledger.entity.AppUser;
import com.pkonto.finledger.repository.AppUserRepository;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/** Test helpers: create users and authenticate MockMvc requests as them. */
final class TestUsers {

    private TestUsers() {
    }

    static AppUser create(AppUserRepository userRepository, String username) {
        // The hash is irrelevant: tests authenticate with a mock JWT, not by logging in
        return userRepository.save(new AppUser(username, "not-a-real-hash"));
    }

    // Same effect as "Authorization: Bearer <valid token for this user>"
    static RequestPostProcessor as(AppUser user) {
        return jwt().jwt(token -> token
                .subject(user.getUsername())
                .claim("uid", user.getId()));
    }
}