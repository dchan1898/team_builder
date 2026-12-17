package com.capstone.backend.grading;

import com.capstone.backend.common.SessionUsers;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * API entry: accepts only question ID + student answer.
 * Never trusts client-supplied rubric, correct answer or approval status.
 * Disabled by default until a signed approved question bank is available.
 */
@RestController
@RequestMapping("/api/grading")
public class ShortAnswerGradingController {
    public record Request(@NotBlank String questionId, @NotBlank @Size(max=10000) String answer) {}

    private final SessionUsers sessions;
    private final ApprovedQuestionStore approved;
    private final ShortAnswerGradingService grader;
    private final boolean enabled;

    public ShortAnswerGradingController(SessionUsers sessions, ApprovedQuestionStore approved,
                                        ShortAnswerGradingService grader,
                                        @Value("${ai.grading.enabled:false}") boolean enabled) {
        this.sessions = sessions;
        this.approved = approved;
        this.grader = grader;
        this.enabled = enabled;
    }

    @PostMapping("/short-answer")
    public ShortAnswerGradingService.Result grade(@Valid @RequestBody Request request,
                                                   HttpSession session) {
        sessions.require(session);
        if (!enabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI grading is disabled until the approved question bank is connected");
        }
        return grader.grade(approved.load(request.questionId()), request.answer());
    }
}
