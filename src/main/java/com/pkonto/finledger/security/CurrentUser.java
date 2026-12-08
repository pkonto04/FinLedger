package com.pkonto.finledger.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

/** Reads the authenticated user's id from the JWT's "uid" claim. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Long id(Jwt jwt) {
        if (jwt == null || !(jwt.getClaim("uid") instanceof Number uid)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token has no user id");
        }
        return uid.longValue();
    }
}