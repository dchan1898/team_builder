package com.capstone.backend.learning;

import com.capstone.ai.assessment.AssessmentEngine;
import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.QuestionType;
import com.capstone.ai.assessment.Stage;
import com.capstone.backend.grading.ApprovedQuestionStore;
import com.capstone.backend.grading.ShortAnswerGradingService;
import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

/** Missing/disabled AI must not consume a review attempt or create a false verdict. */
@SpringBootTest(properties = "ai.grading.enabled=false")
class LiveAssessmentAiUnavailableTest {
    @Autowired LiveAssessmentService live;
    @Autowired SignedQuestionCatalog bank;
    @Autowired DiagnosisItemStore issuing;
    @Autowired DiagnosisAnswerRepository answers;
    @Autowired UserRepository users;
    @Autowired ApprovedQuestionStore approved;
    @Autowired ShortAnswerGradingService grader;

    @DynamicPropertySource
    static void signedBank(DynamicPropertyRegistry registry) {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path root = cwd.getFileName().toString().equals("backend") ? cwd.getParent() : cwd;
        registry.add("ai.grading.approved-dir",
            () -> root.resolve("AI/data/approved").toString());
    }

    @Test
    void unavailableAiRejectsBeforePersistingTheAnswerAndPreservesTheIssuedQuestion() {
        long userId = users.save(new User(UUID.randomUUID() + "@example.test", "fixture")).getId();
        var round = live.start(userId, Stage.BASIC, AssessmentEngine.Mode.LEVEL);
        var version = bank.candidates(round.diagnosisId(), userId, "PY-BAS-01", Difficulty.EASY)
            .stream().filter(q -> q.getQuestionType() == QuestionType.SHORT_ANSWER)
            .filter(q -> "AI_REVIEW".equals(approved.readVerified(q.getQuestionKey())
                .document().path("ANSWER_RULE").path("mode").asText()))
            .findFirst().orElseThrow();
        var issued = issuing.issueSigned(round.diagnosisId(), userId, version.getId(), 1,
            "offline-test", bank);
        var approvedQuestion = approved.load(version.getQuestionKey());
        String answer = approvedQuestion.answer();
        for (String keyword : approvedQuestion.requiredKeywords()) {
            if (!answer.contains(keyword)) answer += " " + keyword;
        }
        assertThat(grader.requiresExternalAi(approvedQuestion, answer)).isTrue();
        String submitted = answer;
        assertThatThrownBy(() -> live.submit(userId, round.diagnosisId(), issued.getId(),
            "offline-test-submission", submitted))
            .isInstanceOf(ResponseStatusException.class)
            .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(
            round.diagnosisId(), userId)).isEmpty();
        assertThat(live.next(userId, round.diagnosisId()).question().itemId())
            .isEqualTo(issued.getId());
    }
}
