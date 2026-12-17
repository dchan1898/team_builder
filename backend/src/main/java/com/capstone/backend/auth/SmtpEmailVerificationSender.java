package com.capstone.backend.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("smtp")
public class SmtpEmailVerificationSender implements EmailVerificationSender {

    private static final Logger log =
        LoggerFactory.getLogger(SmtpEmailVerificationSender.class);

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpEmailVerificationSender(
            JavaMailSender mailSender,
            @Value("${spring.mail.username}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[충주 같이공부] 이메일 인증 코드");
        message.setText(
            "이메일 인증 코드는 " + code + " 입니다.\n\n"
            + "5분 안에 인증 화면에 입력해주세요.\n"
            + "본인이 요청하지 않았다면 이 메일을 무시해주세요."
        );

        try {
            mailSender.send(message);
                } catch (MailException e) {
            log.error("SMTP 인증 메일 발송 실패: {}", e.getClass().getSimpleName());
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "인증 메일 발송에 실패했습니다. 잠시 후 다시 시도해주세요."
            );
        }
    }
}