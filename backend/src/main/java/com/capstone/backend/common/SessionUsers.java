package com.capstone.backend.common;

import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class SessionUsers {

    public static final String LOGIN_USER_ID = "LOGIN_USER_ID";

    private final UserRepository users;

    public SessionUsers(UserRepository users) {
        this.users = users;
    }

    public User require(HttpSession session) {
        if (session == null
                || !(session.getAttribute(LOGIN_USER_ID) instanceof Long id)) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "로그인이 필요합니다."
            );
        }

        User user = users.findById(id)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "다시 로그인해주세요."
            ));

        if (!user.isEmailVerified()) {
            session.removeAttribute(LOGIN_USER_ID);

            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "이메일 인증을 먼저 완료해주세요."
            );
        }

        return user;
    }
}