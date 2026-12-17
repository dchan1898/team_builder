package com.capstone.backend.user;

import com.capstone.backend.common.SessionUsers;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    private final ProfileRepository profiles;
    private final SessionUsers sessions;

    public ProfileController(ProfileRepository profiles, SessionUsers sessions) {
        this.profiles = profiles;
        this.sessions = sessions;
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ProfileRequest getMyProfile(HttpSession session) {
        Profile profile = requireProfile(session);
        return new ProfileRequest(profile.getName(), profile.getUniversity(), profile.getMajor(), profile.getDesiredRole(),
            profile.getTechStack(), profile.getIntroduction(), profile.getAvailability(), profile.getProfileVisibility());
    }

    @PutMapping("/me")
    @Transactional
    public ProfileRequest updateMyProfile(@Valid @RequestBody ProfileRequest request, HttpSession session) {
        Profile profile = requireProfile(session);
        profile.update(request.name(), request.university(), request.major(), request.desiredRole(),
            request.techStack(), request.introduction(), request.availability(), request.profileVisibility());
        return request;
    }

    private Profile requireProfile(HttpSession session) {
        return profiles.findByUser(sessions.require(session))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "프로필을 찾을 수 없습니다."));
    }
}
