package com.capstone.backend.auth;

public interface EmailVerificationSender {

    void send(String email, String code);
}