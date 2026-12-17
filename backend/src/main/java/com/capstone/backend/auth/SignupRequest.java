package com.capstone.backend.auth;

import java.nio.charset.StandardCharsets;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignupRequest(
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Size(max = 72) String password,
    @NotBlank String university,
    @NotBlank @Size(min = 2, max = 20) String nickname
) {
    public SignupRequest {
        if (email != null) {
            email = email.strip().toLowerCase(java.util.Locale.ROOT);
        }

        if (nickname != null) {
            nickname = nickname.strip();
        }

        if (password != null
                && password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                "비밀번호는 UTF-8 기준 72바이트 이하로 입력해주세요."
            );
        }
    }
}