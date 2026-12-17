package com.capstone.backend.auth;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class SignupRateLimiter {

    @org.springframework.beans.factory.annotation.Value("${app.auth.signup-max-requests:10}")
    private int maxRequests = 10;
    private static final int MAX_ENTRIES = 10_000;
    private static final long WINDOW_NANOS =
        Duration.ofMinutes(10).toNanos();

    private final Map<String, Window> windows = new HashMap<>();

    public synchronized void check(String address) {
        long now = System.nanoTime();

        windows.entrySet().removeIf(
            entry -> now - entry.getValue().startedAt >= WINDOW_NANOS
        );

        Window window = windows.get(address);

        if (window == null) {
            if (windows.size() >= MAX_ENTRIES) {
                throw limited();
            }

            window = new Window(now);
            windows.put(address, window);
        }

        if (window.requests >= maxRequests) {
            throw limited();
        }

        window.requests++;
    }

    private ResponseStatusException limited() {
        return new ResponseStatusException(
            HttpStatus.TOO_MANY_REQUESTS,
            "회원가입 요청이 너무 많습니다. 10분 후 다시 시도해주세요."
        );
    }

    private static final class Window {
        private final long startedAt;
        private int requests;

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }
    }
}