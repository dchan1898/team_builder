package com.capstone.backend.learning;

import com.capstone.ai.assessment.AssessmentEngine.Mode;
import com.capstone.ai.assessment.Stage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Real signed-question assessments; local mock mode uses an isolated diagnostic session. */
@RestController
@RequestMapping("/api/diagnoses")
public class LiveAssessmentController {
    public record StartRequest(@NotNull Stage stageId, @NotNull Mode assessmentMode) {}
    public record AnswerRequest(@NotBlank String submissionKey,
                                @NotBlank @Size(max = 10000) String answer) {}

    private final DiagnosisSessionUsers sessionUsers;
    private final LiveAssessmentService service;

    public LiveAssessmentController(DiagnosisSessionUsers sessionUsers, LiveAssessmentService service) {
        this.sessionUsers = sessionUsers;
        this.service = service;
    }

    @GetMapping("/catalog")
    public List<LiveAssessmentService.StageAccess> catalog(HttpServletRequest request) {
        return service.catalog(sessionUsers.require(request).getId());
    }

    @PostMapping
    public LiveAssessmentService.Started start(@Valid @RequestBody StartRequest body,
                                                HttpServletRequest request) {
        return service.start(sessionUsers.require(request).getId(), body.stageId(), body.assessmentMode());
    }

    @PostMapping("/{roundId}/next")
    public LiveAssessmentService.Next next(@PathVariable long roundId, HttpServletRequest request) {
        return service.next(sessionUsers.require(request).getId(), roundId);
    }

    @PostMapping("/{roundId}/items/{itemId}/answer")
    public LiveAssessmentService.Graded answer(@PathVariable long roundId,
            @PathVariable long itemId, @Valid @RequestBody AnswerRequest body,
            HttpServletRequest request) {
        return service.submit(sessionUsers.require(request).getId(), roundId, itemId,
            body.submissionKey(), body.answer());
    }

    @PostMapping("/{roundId}/items/{itemId}/retry")
    public LiveAssessmentService.Graded retry(@PathVariable long roundId,
                                               @PathVariable long itemId,
                                               HttpServletRequest request) {
        return service.retry(sessionUsers.require(request).getId(), roundId, itemId);
    }

    @PostMapping("/{roundId}/finish")
    public LiveAssessmentService.Result finish(@PathVariable long roundId, HttpServletRequest request) {
        return service.finish(sessionUsers.require(request).getId(), roundId);
    }

    @GetMapping("/me")
    public List<LiveAssessmentService.History> history(HttpServletRequest request) {
        return service.history(sessionUsers.require(request).getId());
    }

    @GetMapping("/{roundId}/result")
    public LiveAssessmentService.Result result(@PathVariable long roundId, HttpServletRequest request) {
        return service.result(sessionUsers.require(request).getId(), roundId);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public java.util.Map<String, String> invalid(IllegalArgumentException ex) {
        return java.util.Map.of("message", "잘못된 평가 요청입니다.");
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public java.util.Map<String, String> conflict(IllegalStateException ex) {
        return java.util.Map.of("message", "평가 상태 또는 승인 문항을 확인해주세요.");
    }
}
