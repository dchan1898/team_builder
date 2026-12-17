package com.capstone.backend.auth;

import java.nio.charset.StandardCharsets;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Size(max = 72) String password
) {
    public LoginRequest {
        if (email != null) {
            email = email.strip().toLowerCase(java.util.Locale.ROOT);
        }

        if (password != null
                && password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                "비밀번호는 UTF-8 기준 72바이트 이하로 입력해주세요."
            );
        }
    }
}