package com.capstone.backend.support;

import com.capstone.backend.auth.EmailVerificationSender;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestEmailConfiguration {
    public static final ConcurrentHashMap<String,String> CODES = new ConcurrentHashMap<>();
    public static final java.util.Set<String> FAIL_EMAILS = ConcurrentHashMap.newKeySet();
    @Bean @Primary EmailVerificationSender testSender() {
        return (email, code) -> {
            if (FAIL_EMAILS.contains(email)) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "테스트 발송 실패");
            CODES.put(email, code);
        };
    }
}
