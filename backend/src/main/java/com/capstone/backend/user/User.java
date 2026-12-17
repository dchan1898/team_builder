package com.capstone.backend.user;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String password;

    @Column(name = "email_verified_at") private LocalDateTime emailVerifiedAt;
    @Column(length = 20) private String nickname;
    @Column(name = "verified_school", length = 30) private String verifiedSchool;

    public boolean isEmailVerified() { return emailVerifiedAt != null; }
    public LocalDateTime getEmailVerifiedAt() { return emailVerifiedAt; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getVerifiedSchool() { return verifiedSchool; }
    public void setVerifiedSchool(String school) { verifiedSchool = school; }
    public void verifyEmail() { if (emailVerifiedAt == null) emailVerifiedAt = LocalDateTime.now(); }

    protected User() {}

    public User(String email, String password) {
        this.email = email;
        this.password = password;
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPassword() { return password; }
}
