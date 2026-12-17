package com.capstone.backend.auth;

import com.capstone.backend.common.SessionUsers;
import com.capstone.backend.user.Profile;
import com.capstone.backend.user.ProfileRepository;
import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public static final String PENDING_USER_ID = "PENDING_USER_ID";

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService emailVerificationService;
    private final LoginRateLimiter loginRateLimiter;
    private final SignupRateLimiter signupRateLimiter;

    public AuthController(
        UserRepository userRepository,
        ProfileRepository profileRepository,
        PasswordEncoder passwordEncoder,
        EmailVerificationService emailVerificationService,
        LoginRateLimiter loginRateLimiter,
        SignupRateLimiter signupRateLimiter) {
    this.userRepository = userRepository;
    this.profileRepository = profileRepository;
    this.passwordEncoder = passwordEncoder;
    this.emailVerificationService = emailVerificationService;
    this.loginRateLimiter = loginRateLimiter;
    this.signupRateLimiter = signupRateLimiter;
}

    @PostMapping("/signup")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    public void signup(
        @Valid @RequestBody SignupRequest request,
        HttpServletRequest servletRequest) {

    signupRateLimiter.check(servletRequest.getRemoteAddr());

    String school = SchoolEmailDomains.schoolOf(request.email());
        boolean matchesUniversity = request.university().equals(school);

        if (!matchesUniversity) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "선택한 대학의 학교 이메일을 입력해주세요."
            );
        }

        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "이미 가입된 이메일입니다."
            );
        }

        User user = new User(
            request.email(),
            passwordEncoder.encode(request.password())
        );

        String nickname = request.nickname().strip();
        if (nickname.length() < 2) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "닉네임은 앞뒤 공백을 제외하고 2자 이상이어야 합니다."
            );
        }
        user.setNickname(nickname);

        userRepository.saveAndFlush(user);
        Profile profile = new Profile(user);
        profile.update(nickname, school.equals("KNUT") ? "국립한국교통대학교" : "건국대학교 글로컬캠퍼스", "", "", "", "", "", "");
        profileRepository.save(profile);

        emailVerificationService.issue(user.getId());

        HttpSession session = servletRequest.getSession(true);
        servletRequest.changeSessionId();
        session.removeAttribute(SessionUsers.LOGIN_USER_ID);
        session.setAttribute(PENDING_USER_ID, user.getId());
    }


    @PostMapping("/login")
    public void login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest) {

            loginRateLimiter.check(servletRequest.getRemoteAddr());

            User user = userRepository.findByEmailIgnoreCase(request.email())
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "이메일 또는 비밀번호가 올바르지 않습니다."
            ));

        if (!passwordEncoder.matches(
                request.password(),
                user.getPassword())) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "이메일 또는 비밀번호가 올바르지 않습니다."
            );
        }

        HttpSession session = servletRequest.getSession(true);
        servletRequest.changeSessionId();
        session.removeAttribute(SessionUsers.LOGIN_USER_ID);
        session.removeAttribute(PENDING_USER_ID);

        if (!user.isEmailVerified()) {
            session.setAttribute(PENDING_USER_ID, user.getId());

            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "이메일 인증을 먼저 완료해주세요."
            );
        }

        session.setAttribute(SessionUsers.LOGIN_USER_ID, user.getId());
    }

    @PostMapping("/email/verify")
    public void verifyEmail(
            @RequestBody VerifyEmailRequest request,
            HttpServletRequest servletRequest) {

        Long userId = requirePendingUserId(servletRequest);

        boolean verified = emailVerificationService.verify(
            userId,
            request.code()
        );

        if (!verified) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "인증 코드가 올바르지 않습니다."
            );
        }

        HttpSession session = servletRequest.getSession(false);
        session.removeAttribute(PENDING_USER_ID);
        servletRequest.changeSessionId();
    }

    @PostMapping("/email/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendVerificationCode(
            HttpServletRequest servletRequest) {
        emailVerificationService.issue(
            requirePendingUserId(servletRequest)
        );
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);

        if (session != null) {
            session.invalidate();
        }
    }

    private Long requirePendingUserId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);

        if (session == null
                || !(session.getAttribute(PENDING_USER_ID)
                    instanceof Long userId)) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "인증 대기 정보가 없습니다. 다시 로그인해주세요."
            );
        }

        return userId;
    }

    public record VerifyEmailRequest(String code) {}
}