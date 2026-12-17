package com.capstone.backend.learning;

import com.capstone.ai.assessment.AssessmentEngine.Mode;
import com.capstone.ai.assessment.Stage;
import com.capstone.backend.grading.ApprovedQuestionStore;
import com.capstone.backend.grading.SemanticEvaluator;
import com.capstone.backend.common.SessionUsers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Live signed bank and persistence; semantic evaluator is mocked to prevent billed API calls. */
@org.springframework.context.annotation.Import(com.capstone.backend.support.LegacyAuthTestConfiguration.class)
@SpringBootTest(properties = "ai.grading.enabled=true")
@AutoConfigureMockMvc
class LiveAssessmentFlowTest {
    @Autowired LiveAssessmentService live;
    @Autowired ApprovedQuestionStore approved;
    @Autowired UserRepository users;
    @Autowired UserStageStateRepository states;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired org.springframework.core.env.Environment environment;
    @MockBean SemanticEvaluator semantic;

    @DynamicPropertySource
    static void approvedSource(DynamicPropertyRegistry properties) {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path root = cwd.getFileName().toString().equals("backend") ? cwd.getParent() : cwd;
        properties.add("ai.grading.approved-dir",
            () -> root.resolve("AI/data/approved").toString());
    }

    @BeforeEach
    void semanticJudgement() throws Exception {
        when(semantic.evaluate(any(), anyString()))
            .thenReturn(new SemanticEvaluator.Evaluation(true, true, false, "valid answer"));
    }

    // A few signed canonical answers omit a required G-column keyword.
    // This helper exercises the approved keyword gate, then the *mocked* semantic gate.
    // It does not assert that an arbitrary concatenation is semantically correct.
    private static String passingTestAnswer(com.fasterxml.jackson.databind.JsonNode document) {
        String answer = document.path("answer").asText();
        if ("AI_REVIEW".equals(document.path("ANSWER_RULE").path("mode").asText())) {
            for (var word : document.path("ANSWER_RULE").path("requiredKeywords")) {
                if (!answer.contains(word.asText())) answer += " " + word.asText();
            }
        }
        return answer;
    }

    private long user() {
        User fixture = new User(UUID.randomUUID() + "@example.test", "fixture");
        fixture.verifyEmail();
        return users.save(fixture).getId();
    }

    private List<LiveAssessmentService.Question> complete(long userId, Stage stage, Mode mode) {
        var run = live.start(userId, stage, mode);
        var questions = new ArrayList<LiveAssessmentService.Question>();
        for (int i = 0; i < run.questionCount(); i++) {
            var next = live.next(userId, run.diagnosisId());
            assertThat(next.finished()).isFalse();
            var q = next.question();
            assertThat(q).isNotNull();
            assertThat(q.position()).isEqualTo(i + 1);
            assertThat(q.questionId()).startsWith("Q-PY-");
            assertThat(q.difficulty()).isIn("EASY", "MEDIUM", "HARD", "VERY_HARD");
            questions.add(q);
            var data = approved.readVerified(q.questionId()).document();
            String answer = passingTestAnswer(data);
            if ("MULTIPLE_CHOICE".equals(q.type())) {
                int right = q.choices().indexOf(data.path("options").path("RIGHT").asText());
                assertThat(right).isGreaterThanOrEqualTo(0);
                answer = String.valueOf(right + 1);
            }
            var grade = live.submit(userId, run.diagnosisId(), q.itemId(),
                "submit-" + UUID.randomUUID(), answer);
            assertThat(grade.status()).isEqualTo("CORRECT");
            assertThat(grade.correct()).isTrue();
            assertThat(grade.observedPosterior()).isNotNull();
            if (mode == Mode.LEVEL && stage != Stage.ADVANCED && i == 1) {
                assertThat(grade.nextDifficulty()).isEqualTo("MEDIUM");
            }
        }
        assertThat(live.next(userId, run.diagnosisId()).finished()).isTrue();
        var result = live.finish(userId, run.diagnosisId());
        assertThat(result.stages()).hasSize(1);
        assertThat(result.stages().get(0).evidenceCount()).isEqualTo(run.questionCount());
        assertThat(result.stages().get(0).status()).isEqualTo("AVAILABLE");
        assertThat(result.details().afterPosterior()).isEqualTo(result.stages().get(0).observedPosterior());
        assertThat(result.details().items()).hasSize(run.questionCount());
        for (int i = 0; i < questions.size(); i++) {
            var outcome = result.details().items().get(i);
            assertThat(outcome.position()).isEqualTo(i + 1);
            assertThat(outcome.difficulty()).isEqualTo(questions.get(i).difficulty());
            assertThat(outcome.correct()).isTrue();
        }
        return questions;
    }

    private void completeIncorrect(long userId, Stage stage, Mode mode) {
        var run = live.start(userId, stage, mode);
        for (int i = 0; i < run.questionCount(); i++) {
            var q = live.next(userId, run.diagnosisId()).question();
            var data = approved.readVerified(q.questionId()).document();
            String answer = "definitely not an approved answer";
            if ("MULTIPLE_CHOICE".equals(q.type())) {
                int right = q.choices().indexOf(data.path("options").path("RIGHT").asText());
                assertThat(right).isGreaterThanOrEqualTo(0);
                answer = String.valueOf((right + 1) % q.choices().size() + 1);
            }
            var grade = live.submit(userId, run.diagnosisId(), q.itemId(),
                "wrong-" + UUID.randomUUID(), answer);
            assertThat(grade.status()).isEqualTo("INCORRECT");
        }
        assertThat(live.next(userId, run.diagnosisId()).finished()).isTrue();
        assertThat(live.finish(userId, run.diagnosisId()).stages().get(0).status())
            .isEqualTo("AVAILABLE");
    }

    @Test
    void realSignedQuestionsAdaptiveDifficultyAndPromotionUnlock() {
        long userId = user();
        var initial = live.catalog(userId);
        assertThat(initial).hasSize(4);
        assertThat(initial.get(0).levelUnlocked()).isTrue();
        assertThat(initial.get(0).promotionUnlocked()).isFalse();
        assertThat(initial.get(1).levelUnlocked()).isFalse();
        for (int run = 0; run < 3; run++) {
            var questions = complete(userId, Stage.BASIC, Mode.LEVEL);
            assertThat(questions).hasSize(5);
            var details = live.history(userId).get(0).details();
            assertThat(details.unlock().completed()).isEqualTo(run + 1);
            assertThat(details.unlock().unlocked()).isEqualTo(run == 2);
            assertThat(details.unlock().target()).isEqualTo("PROMOTION");
            if (run == 0) assertThat(details.beforePosterior()).isEqualTo(0.3);
            assertThat(questions.get(0).difficulty()).isEqualTo("EASY");
            assertThat(questions.get(1).difficulty()).isEqualTo("EASY");
            assertThat(questions.get(2).difficulty()).isEqualTo("MEDIUM");
            assertThat(questions.subList(0, 3)).allSatisfy(
                q -> assertThat(q.conceptId()).isEqualTo("PY-BAS-01"));
            assertThat(questions.subList(3, 5)).allSatisfy(
                q -> assertThat(q.conceptId()).isEqualTo("PY-BAS-02"));
        }
        assertThat(live.catalog(userId).get(0).promotionUnlocked()).isTrue();
        assertThat(live.catalog(userId).get(1).levelUnlocked()).isFalse();
        completeIncorrect(userId, Stage.BASIC, Mode.LEVEL);
        var failedLevel = live.history(userId).get(0).details();
        assertThat(failedLevel.items()).allMatch(item -> Boolean.FALSE.equals(item.correct()));
        assertThat(failedLevel.unlock().completed()).isEqualTo(3);
        assertThat(failedLevel.unlock().unlocked()).isTrue();
        assertThat(live.catalog(userId).get(0).promotionUnlocked()).isTrue();
        assertThat(live.catalog(userId).get(1).levelUnlocked()).isFalse();
        for (int run = 0; run < 3; run++) {
            var questions = complete(userId, Stage.BASIC, Mode.PROMOTION);
            assertThat(questions).hasSize(5);
            var progress = live.history(userId).get(0).details().unlock();
            assertThat(progress.target()).isEqualTo("BEGINNER");
            assertThat(progress.completed()).isEqualTo(run + 1);
            assertThat(progress.unlocked()).isEqualTo(run == 2);
            var difficultyOrder = questions.stream().map(LiveAssessmentService.Question::difficulty).toList();
            assertThat(difficultyOrder).isSortedAccordingTo(
                java.util.Comparator.comparingInt(x -> x.equals("EASY") ? 0 : 1));
            assertThat(difficultyOrder.stream().filter("EASY"::equals).count()).isBetween(2L, 3L);
            assertThat(difficultyOrder.stream().filter("MEDIUM"::equals).count()).isBetween(2L, 3L);
        }
        assertThat(live.catalog(userId).get(1).levelUnlocked()).isTrue();
        completeIncorrect(userId, Stage.BASIC, Mode.PROMOTION);
        assertThat(live.history(userId).get(0).details().unlock().unlocked()).isTrue();
        assertThat(live.history(userId).get(0).details().unlock().completed()).isEqualTo(3);
        assertThat(live.history(userId).get(7).details().unlock().completed()).isEqualTo(1);
        var afterFailure = live.catalog(userId);
        assertThat(afterFailure.get(0).levelUnlocked()).isTrue();
        assertThat(afterFailure.get(0).promotionUnlocked()).isTrue();
        assertThat(afterFailure.get(1).levelUnlocked()).isTrue();
        var beginnerQuestions = complete(userId, Stage.BEGINNER, Mode.LEVEL);
        assertThat(beginnerQuestions.stream().map(LiveAssessmentService.Question::difficulty).toList())
            .containsExactly("EASY", "EASY", "MEDIUM", "MEDIUM", "HARD", "HARD", "HARD");
    }

    @Test
    void authenticatedHttpIssueAndAnswerNeverExposeAnswerKeys() throws Exception {
        long userId = user();
        var session = new MockHttpSession();
        session.setAttribute(SessionUsers.LOGIN_USER_ID, userId);
        mvc.perform(get("/api/diagnoses/catalog"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/diagnoses/catalog").session(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].levelUnlocked").value(true));
        String started = mvc.perform(post("/api/diagnoses").session(session)
                .contentType("application/json")
                .content("""
                    {"stageId":"BASIC","assessmentMode":"LEVEL"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questionCount").value(5))
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        long id = mapper.readTree(started).path("diagnosisId").asLong();
        String itemResponse = mvc.perform(post("/api/diagnoses/" + id + "/next").session(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.question.difficulty").value("EASY"))
            .andExpect(jsonPath("$.question.stem").isNotEmpty())
            .andExpect(jsonPath("$.question.answer").doesNotExist())
            .andExpect(jsonPath("$.question.APPROVED_CODE").doesNotExist())
            .andExpect(jsonPath("$.question.ANSWER_RULE").doesNotExist())
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        var question = mapper.readTree(itemResponse).path("question");
        long itemId = question.path("itemId").asLong();
        String again = mvc.perform(post("/api/diagnoses/" + id + "/next").session(session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(mapper.readTree(again).path("question").path("itemId").asLong()).isEqualTo(itemId);
        var signed = approved.readVerified(question.path("questionId").asText()).document();
        String answer = passingTestAnswer(signed);
        if ("MULTIPLE_CHOICE".equals(question.path("type").asText())) {
            String correctOption = signed.path("options").path("RIGHT").asText();
            for (int i = 0; i < question.path("choices").size(); i++) {
                if (correctOption.equals(question.path("choices").get(i).asText())) {
                    answer = String.valueOf(i + 1);
                    break;
                }
            }
        }
        String submitBody = mapper.writeValueAsString(java.util.Map.of(
            "submissionKey", "api-" + UUID.randomUUID(), "answer", answer));
        mvc.perform(post("/api/diagnoses/" + id + "/items/" + itemId + "/answer")
                .session(session).contentType("application/json").content(submitBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CORRECT"))
            .andExpect(jsonPath("$.observedPosterior").isNumber())
            .andExpect(jsonPath("$.reason").value("정답"));
    }

    @Test
    void localMockSessionIsIsolatedOnH2AndRejectedOnMysql() throws Exception {
        var session = new MockHttpSession();
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("mysql", "prod"))) {
            long before = users.count();
            mvc.perform(get("/api/diagnoses/catalog").session(session)
                    .header("X-Local-Diagnosis", "true"))
                .andExpect(status().isForbidden());
            assertThat(users.count()).isEqualTo(before);
            assertThat(session.getAttribute("LOCAL_DIAGNOSIS_USER_ID")).isNull();
            return;
        }
        var other = new MockHttpSession();
        mvc.perform(get("/api/diagnoses/catalog").session(session)
                .header("X-Local-Diagnosis", "true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].levelUnlocked").value(true));
        assertThat(session.getAttribute(SessionUsers.LOGIN_USER_ID)).isNull();
        mvc.perform(get("/api/profile/me").session(session)).andExpect(status().isUnauthorized());
        var started = mvc.perform(post("/api/diagnoses").session(session)
                .header("X-Local-Diagnosis", "true").contentType("application/json")
                .content("{\"stageId\":\"BASIC\",\"assessmentMode\":\"LEVEL\"}"))
            .andExpect(status().isOk()).andReturn().getResponse();
        long id = mapper.readTree(started.getContentAsString()).path("diagnosisId").asLong();
        for (int i = 0; i < 5; i++) {
            var next = mvc.perform(post("/api/diagnoses/" + id + "/next").session(session)
                    .header("X-Local-Diagnosis", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.question.answer").doesNotExist())
                .andExpect(jsonPath("$.question.ANSWER_RULE").doesNotExist())
                .andReturn().getResponse();
            var q = mapper.readTree(next.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("question");
            var signed = approved.readVerified(q.path("questionId").asText()).document();
            assertThat(q.path("stem").asText()).isEqualTo(signed.path("stem").asText());
            String answer = passingTestAnswer(signed);
            if ("MULTIPLE_CHOICE".equals(q.path("type").asText())) {
                var right = signed.path("options").path("RIGHT").asText();
                for (int j = 0; j < q.path("choices").size(); j++) {
                    if (right.equals(q.path("choices").get(j).asText())) answer = String.valueOf(j + 1);
                }
            }
            mvc.perform(post("/api/diagnoses/" + id + "/items/" + q.path("itemId").asLong() + "/answer")
                    .session(session).header("X-Local-Diagnosis", "true").contentType("application/json")
                    .content(mapper.writeValueAsString(java.util.Map.of("answer", answer,
                        "submissionKey", UUID.randomUUID().toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correct").value(true));
        }
        mvc.perform(post("/api/diagnoses/" + id + "/finish").session(session)
                .header("X-Local-Diagnosis", "true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.details.items.length()").value(5));
        mvc.perform(get("/api/diagnoses/me").session(session).header("X-Local-Diagnosis", "true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].diagnosisId").value(id));
        mvc.perform(get("/api/diagnoses/" + id + "/result").session(other)
                .header("X-Local-Diagnosis", "true")).andExpect(status().isNotFound());
        mvc.perform(get("/api/diagnoses/me").session(other).header("X-Local-Diagnosis", "true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        session.setAttribute(SessionUsers.LOGIN_USER_ID, user());
        mvc.perform(get("/api/diagnoses/me").session(session))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/diagnoses/me").session(session).header("X-Local-Diagnosis", "true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].diagnosisId").value(id));
        mvc.perform(get("/api/diagnoses/catalog").header("X-Local-Diagnosis", "true")
                .with(request -> { request.setRemoteAddr("192.0.2.10"); return request; }))
            .andExpect(status().isForbidden());
    }

    @Test
    void rollingTwoAnswersDriveRealIssuanceAndPersistedBkt() {
        long userId = user();
        var run = live.start(userId, Stage.BASIC, Mode.LEVEL);
        boolean[] verdicts = {false, true, true, false, false};
        String[] difficulties = {"EASY", "EASY", "EASY", "MEDIUM", "MEDIUM"};
        String[] nextDifficulties = {"EASY", "EASY", "MEDIUM", "MEDIUM", "EASY"};
        var params = com.capstone.ai.bkt.BktParameters.defaults();
        double prior = params.pL0();
        double expectedPosterior = prior;
        for (int i = 0; i < verdicts.length; i++) {
            var q = live.next(userId, run.diagnosisId()).question();
            assertThat(q.difficulty()).isEqualTo(difficulties[i]);
            var data = approved.readVerified(q.questionId()).document();
            boolean correct = verdicts[i];
            boolean multiple = "MULTIPLE_CHOICE".equals(q.type());
            String answer = correct ? passingTestAnswer(data) : "!";
            if (multiple) {
                int right = q.choices().indexOf(data.path("options").path("RIGHT").asText());
                assertThat(right).isGreaterThanOrEqualTo(0);
                answer = String.valueOf(correct ? right + 1 : (right + 1) % q.choices().size() + 1);
            }
            double g = multiple ? (q.choices().size() == 3 ? .333 : .200) : .100;
            double numerator = prior * (correct ? .9 : .1);
            double raw = numerator / (numerator + (1-prior) * (correct ? g : 1-g));
            double weight = i == 2 || i == 4 ? .117 : .100;
            expectedPosterior = prior + weight * (raw-prior);
            // Two EASY correct answers and two MEDIUM incorrect answers use their own table.
            double t = i == 2 ? .010 : i == 4 ? -.015 : 0;
            prior = expectedPosterior + t * (t < 0 ? expectedPosterior : 1-expectedPosterior);
            var grade = live.submit(userId, run.diagnosisId(), q.itemId(),
                "rolling-" + UUID.randomUUID(), answer);
            assertThat(grade.correct()).isEqualTo(correct);
            assertThat(grade.nextDifficulty()).isEqualTo(nextDifficulties[i]);
            assertThat(grade.observedPosterior()).isCloseTo(expectedPosterior, within(1e-12));
            var state = states.findByUserIdAndStageOrder(userId, 1).orElseThrow();
            assertThat(state.getNextQuestionPrior()).isCloseTo(prior, within(1e-12));
        }
        var completed = live.finish(userId, run.diagnosisId());
        assertThat(completed.stages().get(0).observedPosterior()).isCloseTo(expectedPosterior, within(1e-12));
        assertThat(completed.stages().get(0).nextQuestionPrior()).isCloseTo(prior, within(1e-12));
    }

    @Test
    void signedTransferRecoversLegacyEndpointsAndPersistsWeightedPrior() {
        var params = com.capstone.ai.bkt.BktParameters.defaults();
        for (boolean correct : new boolean[]{false, true}) {
            long userId = user();
            double prior = correct ? 0.0 : 1.0;
            states.save(new UserStageState(users.findById(userId).orElseThrow(), 1,
                prior, prior, "2.3.0"));
            var run = live.start(userId, Stage.BASIC, Mode.LEVEL);
            double posterior = prior;
            for (int i = 0; i < run.questionCount(); i++) {
                var q = live.next(userId, run.diagnosisId()).question();
                var data = approved.readVerified(q.questionId()).document();
                boolean multiple = "MULTIPLE_CHOICE".equals(q.type());
                String answer = correct ? passingTestAnswer(data) : "!";
                if (multiple) {
                    int right = q.choices().indexOf(data.path("options").path("RIGHT").asText());
                    assertThat(right).isGreaterThanOrEqualTo(0);
                    answer = String.valueOf(correct ? right + 1 : (right + 1) % q.choices().size() + 1);
                }
                double g = multiple ? (q.choices().size() == 3 ? .333 : .200) : .100;
                double numerator = prior * (correct ? .9 : .1);
                double raw = numerator / (numerator + (1 - prior) * (correct ? g : 1-g));
                double[] weights = {.100, .117, .133, .150, .150};
                // BASIC all-correct issues EASY,EASY,MEDIUM,MEDIUM,MEDIUM.
                // BASIC all-wrong remains EASY throughout.
                double[] transfers = correct
                    ? new double[]{0, .010, (2*.010+.0065)/3, (2*.010+2*.013)/4, (2*.010+3*.027)/5}
                    : new double[]{0, -.017, -.033, -.050, -.050};
                posterior = prior + weights[i] * (raw-prior);
                double nominal = transfers[i];
                prior = posterior + nominal * (correct ? 1 - posterior : posterior);
                var grade = live.submit(userId, run.diagnosisId(), q.itemId(), "signed-" + UUID.randomUUID(), answer);
                assertThat(grade.correct()).isEqualTo(correct);
                assertThat(grade.observedPosterior()).isCloseTo(posterior, within(1e-12));
                var state = states.findByUserIdAndStageOrder(userId, 1).orElseThrow();
                assertThat(state.getParameterVersion()).isEqualTo("2.9.0");
                assertThat(state.getObservedPosterior()).isCloseTo(posterior, within(1e-12));
                assertThat(state.getNextQuestionPrior()).isCloseTo(prior, within(1e-12));
                if (i == 1) assertThat(prior).isCloseTo(correct ? .010 : .983, within(1e-12));
                if (i >= 2) assertThat(posterior).isBetween(0.0, 1.0).isNotEqualTo(correct ? 0.0 : 1.0);
            }
            var completed = live.finish(userId, run.diagnosisId());
            assertThat(completed.parameterVersion()).isEqualTo("2.9.0");
            assertThat(completed.stages().get(0).observedPosterior()).isCloseTo(posterior, within(1e-12));
            assertThat(completed.stages().get(0).nextQuestionPrior()).isCloseTo(prior, within(1e-12));
        }
    }

    @Test
    void wrongPairDoesNotIncreaseDifficultyAndCannotUnlockPromotion() {
        long userId = user();
        var run = live.start(userId, Stage.BASIC, Mode.LEVEL);
        for (int n = 0; n < 2; n++) {
            var question = live.next(userId, run.diagnosisId()).question();
            assertThat(question.difficulty()).isEqualTo("EASY");
            String wrong = "definitely not an approved answer";
            if ("MULTIPLE_CHOICE".equals(question.type())) {
                var document = approved.readVerified(question.questionId()).document();
                int right = question.choices().indexOf(document.path("options").path("RIGHT").asText());
                wrong = String.valueOf((right + 1) % question.choices().size() + 1);
            }
            var response = live.submit(userId, run.diagnosisId(), question.itemId(),
                "wrong-" + UUID.randomUUID(), wrong);
            assertThat(response.status()).isEqualTo("INCORRECT");
            assertThat(response.nextDifficulty()).isEqualTo("EASY");
        }
        assertThat(live.catalog(userId).get(0).promotionUnlocked()).isFalse();
        assertThat(live.next(userId, run.diagnosisId()).question().difficulty()).isEqualTo("EASY");
    }
}
