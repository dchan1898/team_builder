package com.capstone.backend.auth;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class LoginRateLimiterTest {

    @Test
    void eleventhRequestIsRejected() {
        LoginRateLimiter limiter = new LoginRateLimiter();

        for (int i = 0; i < 10; i++) {
            limiter.check("192.0.2.1");
        }

        ResponseStatusException error = assertThrows(
            ResponseStatusException.class,
            () -> limiter.check("192.0.2.1")
        );

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
    }

    @Test
    void differentAddressesHaveSeparateLimits() {
        LoginRateLimiter limiter = new LoginRateLimiter();

        for (int i = 0; i < 10; i++) {
            limiter.check("192.0.2.1");
        }

        assertDoesNotThrow(() -> limiter.check("192.0.2.2"));
    }
}