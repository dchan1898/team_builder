package com.capstone.backend.auth;

import com.capstone.backend.user.User;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "email_verifications")
public class EmailVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false)
    private String codeHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private LocalDateTime issuedAt;

    @Column(nullable = false)
    private int failedAttempts;

    private LocalDateTime usedAt;

    protected EmailVerification() {}

    public EmailVerification(
            User user,
            String codeHash,
            LocalDateTime issuedAt,
            LocalDateTime expiresAt) {
        this.user = user;
        renew(codeHash, issuedAt, expiresAt);
    }

    public void renew(
            String codeHash,
            LocalDateTime issuedAt,
            LocalDateTime expiresAt) {
        this.codeHash = codeHash;
        this.issuedAt = issuedAt;
        this.expiresAt = expiresAt;
        this.failedAttempts = 0;
        this.usedAt = null;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public LocalDateTime getIssuedAt() {
        return issuedAt;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public LocalDateTime getUsedAt() {
        return usedAt;
    }

    public void recordFailure() {
        failedAttempts++;
    }

    public void markUsed(LocalDateTime now) {
        usedAt = now;
    }
}