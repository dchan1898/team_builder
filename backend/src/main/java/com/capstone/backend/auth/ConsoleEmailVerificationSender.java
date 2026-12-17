package com.capstone.backend.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local & !prod & !smtp")
@ConditionalOnProperty(
    name = "app.email-verification.console-enabled",
    havingValue = "true"
)
public class ConsoleEmailVerificationSender
        implements EmailVerificationSender {

    private static final Logger log =
        LoggerFactory.getLogger(ConsoleEmailVerificationSender.class);

    @Override
    public void send(String email, String code) {
        log.info("[로컬 테스트용] 이메일: {}, 인증 코드: {}", email, code);
    }
}