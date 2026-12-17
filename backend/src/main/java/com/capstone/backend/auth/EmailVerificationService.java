package com.capstone.backend.auth;

import com.capstone.backend.user.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailVerificationService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int EXPIRATION_MINUTES = 5;
    private static final int RESEND_INTERVAL_SECONDS = 60;

    private final EmailVerificationRepository verifications;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationSender sender;
    private final EntityManager entityManager;
    private final SecureRandom random = new SecureRandom();

    public EmailVerificationService(
            EmailVerificationRepository verifications,
            PasswordEncoder passwordEncoder,
            org.springframework.beans.factory.ObjectProvider<EmailVerificationSender> senders,
            EntityManager entityManager) {
        this.verifications = verifications;
        this.passwordEncoder = passwordEncoder;
        this.sender = senders.getIfAvailable(() -> (email, code) -> {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "메일 발송이 설정되지 않았습니다. local 또는 smtp 실행 설정을 확인해주세요.");
        });
        this.entityManager = entityManager;
    }

    @Transactional
    public void issue(Long userId) {
        User user = requireUserForUpdate(userId);

        if (user.isEmailVerified()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "이미 이메일 인증이 완료되었습니다."
            );
        }

        if (SchoolEmailDomains.schoolOf(user.getEmail()) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "기존 계정에 학교 이메일이 필요합니다. 담당자에게 계정 이전을 요청해주세요.");
        }
        LocalDateTime now = LocalDateTime.now();

        EmailVerification verification =
            verifications.findByUserIdForUpdate(userId).orElse(null);

        if (verification != null
                && now.isBefore(verification.getIssuedAt()
                    .plusSeconds(RESEND_INTERVAL_SECONDS))) {
            throw new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                "인증 코드 재전송은 60초 후에 가능합니다."
            );
        }

        String code = String.format(
            Locale.ROOT,
            "%06d",
            random.nextInt(1_000_000)
        );

        String codeHash = passwordEncoder.encode(code);
        LocalDateTime expiresAt = now.plusMinutes(EXPIRATION_MINUTES);

        if (verification == null) {
            verification = new EmailVerification(
                user,
                codeHash,
                now,
                expiresAt
            );
        } else {
            verification.renew(codeHash, now, expiresAt);
        }

        verifications.saveAndFlush(verification);
        sender.send(user.getEmail(), code);
    }

    @Transactional
    public boolean verify(Long userId, String code) {
        User user = requireUserForUpdate(userId);

        if (user.isEmailVerified()) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "이미 이메일 인증이 완료되었습니다."
            );
        }

        EmailVerification verification =
            verifications.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "인증 코드를 먼저 요청해주세요."
                ));

        LocalDateTime now = LocalDateTime.now();

        if (verification.getUsedAt() != null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "이미 사용한 인증 코드입니다."
            );
        }

        if (!now.isBefore(verification.getExpiresAt())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "인증 코드가 만료되었습니다. 다시 요청해주세요."
            );
        }

        if (verification.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            throw new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                "인증 시도 횟수를 초과했습니다. 코드를 다시 요청해주세요."
            );
        }

        if (code == null
                || !code.matches("[0-9]{6}")
                || !passwordEncoder.matches(
                    code,
                    verification.getCodeHash()
                )) {
            verification.recordFailure();
            return false;
        }

        String school = SchoolEmailDomains.schoolOf(user.getEmail());

        if (school == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "지원하는 학교 이메일만 인증할 수 있습니다."
            );
        }

        user.setVerifiedSchool(school);

        user.verifyEmail();
        verification.markUsed(now);
        return true;
    }

    private User requireUserForUpdate(Long userId) {
        if (userId == null) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "인증을 진행할 회원 정보가 없습니다."
            );
        }

        User user = entityManager.find(
            User.class,
            userId,
            LockModeType.PESSIMISTIC_WRITE
        );

        if (user == null) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "다시 회원가입하거나 로그인해주세요."
            );
        }

        return user;
    }
}