package com.capstone.backend.learning;

import com.capstone.ai.assessment.AssessmentEngine.Mode;
import com.capstone.ai.assessment.Stage;
import com.capstone.ai.assessment.QuestionType;
import com.capstone.ai.bkt.BktCalculator;
import com.capstone.ai.bkt.BktParameters;
import com.capstone.backend.grading.ApprovedQuestionStore;
import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import static com.capstone.backend.learning.DiagnosisGradeAttempt.Verdict.*;
import static com.capstone.backend.learning.DiagnosisRound.Type.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest
class AiDiagnosisPersistenceTest {
    @Autowired DiagnosisAssessmentStore assessments;
    @Autowired DiagnosisItemStore issuing;
    @Autowired DiagnosisQuestionBank bank;
    @Autowired LearningConceptRepository concepts;
    @Autowired UserRepository users;
    @Autowired DiagnosisRoundRepository rounds;
    @Autowired QuestionVersionRepository questions;
    @Autowired DiagnosisAnswerRepository answers;
    @Autowired DiagnosisGradeAttemptRepository attempts;
    @Autowired DiagnosisStageResultRepository results;
    @Autowired UserStageStateRepository states;
    @Autowired LearningObservationRepository observations;
    @Autowired TransactionTemplate transactions;
    @Autowired ObjectMapper mapper;
    @MockBean ApprovedQuestionStore approved;

    @Test
    void idempotentSubmissionReviewRetryAndRollbackThenFinalizeExactlyOnce() throws Exception {
        var fixture = fixture();
        long round = start(fixture);
        long item = issue(fixture, round, fixture.version());
        var submitted = assessments.submit(fixture.user(), round, item, "submission", "same answer");
        assertThat(assessments.submit(fixture.user(), round, item, "submission", "same answer")).isEqualTo(submitted);
        assertThatThrownBy(() -> assessments.submit(fixture.user(), round, item, "submission", "different"))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> assessments.beginGrade(fixture.reviewer(), round, submitted.answerId(), "rules", "mock"))
            .isInstanceOf(NoSuchElementException.class);
        var first = assessments.beginGrade(fixture.user(), round, submitted.answerId(), "rules", "mock");
        assertThat(first.contentSha256()).isEqualTo("a".repeat(64));
        assertThat(assessments.recordGrade(fixture.user(), round, submitted.answerId(), first.attemptId(), NEEDS_REVIEW, "TIMEOUT")
            .correct()).isNull();
        assertThat(observations.countByAnswerId(submitted.answerId())).isZero();
        assertThat(states.findByUserIdAndStageOrder(fixture.user(), 1)).isEmpty();
        assertThatThrownBy(() -> issuing.issue(round, fixture.user(), fixture.version(), 2, null))
            .hasRootCauseInstanceOf(IllegalStateException.class);

        var second = assessments.beginGrade(fixture.user(), round, submitted.answerId(), "rules", "mock");
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            assessments.recordGrade(fixture.user(), round, submitted.answerId(), second.attemptId(), CORRECT, "FIXTURE");
            throw new IllegalStateException("forced rollback after writes");
        })).hasMessage("forced rollback after writes");
        assertThat(answers.findById(submitted.answerId()).orElseThrow().isCorrect()).isNull();
        assertThat(attempts.findById(second.attemptId()).orElseThrow().getVerdict()).isEqualTo(RUNNING);
        assertThat(observations.countByAnswerId(submitted.answerId())).isZero();
        assertThat(states.findByUserIdAndStageOrder(fixture.user(), 1)).isEmpty();

        Callable<DiagnosisAssessmentStore.Submission> finalize =
            () -> assessments.recordGrade(fixture.user(), round, submitted.answerId(), second.attemptId(), CORRECT, "FIXTURE");
        assertThat(parallel(finalize, finalize)).allSatisfy(answer -> assertThat(answer.correct()).isTrue());
        assertThat(observations.countByAnswerId(submitted.answerId())).isEqualTo(1);
        assertThat(states.findByUserIdAndStageOrder(fixture.user(), 1).orElseThrow().getAnswerCount()).isEqualTo(1);
        assertThat(assessments.submit(fixture.user(), round, item, "submission", "same answer").verdict()).isEqualTo(CORRECT);
    }

    @Test
    void runAllocationAndDifferentAnswersSerializeForTheSameUserAndStage() throws Exception {
        var fixture = fixture();
        var created = parallel(() -> start(fixture), () -> start(fixture));
        assertThat(created).extracting(id -> rounds.findById(id).orElseThrow().getRunNumber())
            .containsExactlyInAnyOrder(1, 2);
        long first = created.get(0);
        long second = created.get(1);
        long firstAnswer = assessments.submit(fixture.user(), first, issue(fixture, first, fixture.version()), "one", "answer").answerId();
        long secondAnswer = assessments.submit(fixture.user(), second, issue(fixture, second, fixture.version()), "two", "answer").answerId();
        long firstAttempt = assessments.beginGrade(fixture.user(), first, firstAnswer, "rules", null).attemptId();
        long secondAttempt = assessments.beginGrade(fixture.user(), second, secondAnswer, "rules", null).attemptId();
        parallel(() -> assessments.recordGrade(fixture.user(), first, firstAnswer, firstAttempt, CORRECT, null),
                 () -> assessments.recordGrade(fixture.user(), second, secondAnswer, secondAttempt, CORRECT, null));
        assertThat(observations.countByAnswerId(firstAnswer)).isEqualTo(1);
        assertThat(observations.countByAnswerId(secondAnswer)).isEqualTo(1);
        var state = states.findByUserIdAndStageOrder(fixture.user(), 1).orElseThrow();
        assertThat(state.getAnswerCount()).isEqualTo(2);
        var params = BktParameters.defaults();
        double firstPosterior = BktCalculator.observe(params.pL0(), true, params, QuestionType.SHORT_ANSWER, 0);
        assertThat(state.getObservedPosterior()).isEqualTo(
            BktCalculator.observe(firstPosterior, true, params, QuestionType.SHORT_ANSWER, 0));
    }

    @Test
    void completedStageSnapshotUsesPinnedRoundHistoryAndStableRandomChoices() throws Exception {
        var fixture = fixture();
        long round = start(fixture);
        for (int position = 1; position <= 5; position++) {
            String question = fixture.question() + "-" + position;
            var document = mapper.createObjectNode().put("questionId", question).put("conceptId", fixture.concept())
                .put("type", "MULTIPLE_CHOICE").put("stageId", "BASIC").put("difficulty", "EASY")
                .put("schemaVersion", "5.0.0").put("stem", "Pick one").put("answer", "choice A")
                .put("multipleChoiceKind", "THREE_CHOICE").put("APPROVED_CODE", "123456");
            document.putObject("options").put("RIGHT", "choice A").put("WRONG_ANS_1", "choice B").put("WRONG_ANS_2", "choice C");
            document.putObject("optionPlacement").put("mode", "RANDOM");
            when(approved.readVerified(question)).thenReturn(new ApprovedQuestionStore.VerifiedQuestion(document, "a".repeat(64)));
            long version = bank.importApproved(fixture.reviewer(), question);
            long item = issuing.issue(round, fixture.user(), version, position, null).getId();
            var visible = bank.studentQuestion(fixture.user(), round, item);
            assertThat(visible.choices()).containsExactlyInAnyOrder("choice A", "choice B", "choice C");
            assertThat(visible).isEqualTo(bank.studentQuestion(fixture.user(), round, item));
            assertThat(mapper.writeValueAsString(visible)).doesNotContain("RIGHT", "rightPosition", "APPROVED_CODE");
            long answer = assessments.submit(fixture.user(), round, item, "key-" + position, "1").answerId();
            long attempt = assessments.beginGrade(fixture.user(), round, answer, "rules", null).attemptId();
            assessments.recordGrade(fixture.user(), round, answer, attempt, position % 2 == 0 ? INCORRECT : CORRECT, null);
        }
        assessments.finish(fixture.user(), round);
        var result = results.findByRoundIdAndRoundUserId(round, fixture.user()).get(0);
        var state = states.findByUserIdAndStageOrder(fixture.user(), 1).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(DiagnosisStageResult.Status.AVAILABLE);
        assertThat(result.getEvidenceCount()).isEqualTo(5);
        assertThat(result.getObservedPosterior()).isEqualTo(state.getObservedPosterior());
        assertThat(result.getNextQuestionPrior()).isEqualTo(state.getNextQuestionPrior());
        assertThat(rounds.findById(round).orElseThrow().getPolicyVersion()).isEqualTo(DiagnosisAssessmentStore.POLICY_VERSION);
    }

    @Test
    void exhaustedReviewClosesPreAndPostExcludesAllRevisionsAndWithdrawnQuestions() throws Exception {
        var fixture = fixture();
        long pre = start(fixture);
        long item = issue(fixture, pre, fixture.version());
        var publicQuestion = bank.studentQuestion(fixture.user(), pre, item);
        assertThat(mapper.writeValueAsString(publicQuestion)).doesNotContain("ANSWER_RULE", "APPROVED_CODE", "secret answer");
        assertThatThrownBy(() -> bank.studentQuestion(fixture.reviewer(), pre, item)).isInstanceOf(NoSuchElementException.class);
        long answer = assessments.submit(fixture.user(), pre, item, "review", "answer").answerId();
        for (int i = 1; i <= 3; i++) {
            var work = assessments.beginGrade(fixture.user(), pre, answer, "rules", "mock");
            assessments.recordGrade(fixture.user(), pre, answer, work.attemptId(), NEEDS_REVIEW, "UNCERTAIN");
            assertThat(attempts.findById(work.attemptId()).orElseThrow().getAttemptNumber()).isEqualTo(i);
        }
        assertThatThrownBy(() -> assessments.beginGrade(fixture.user(), pre, answer, "rules", "mock"))
            .isInstanceOf(IllegalStateException.class);
        assessments.finish(fixture.user(), pre);
        var result = results.findByRoundIdAndRoundUserId(pre, fixture.user()).get(0);
        assertThat(result.getObservedPosterior()).isNull();
        assertThat(result.getNextQuestionPrior()).isNull();
        assertThat(result.getEvidenceCount()).isZero();
        assertThat(result.getStatus()).isEqualTo(DiagnosisStageResult.Status.DEFERRED);
        assertThat(result.getReasonCode()).isEqualTo("NEEDS_REVIEW");
        assertThat(observations.countByAnswerId(answer)).isZero();

        long post = assessments.start(fixture.user(), POST, Mode.LEVEL, Stage.BASIC, pre);
        assertThat(rounds.findById(post).orElseThrow().getPreRoundId()).isEqualTo(pre);
        assertThatThrownBy(() -> assessments.start(fixture.user(), POST, Mode.PROMOTION, Stage.BASIC, pre))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> assessments.start(fixture.reviewer(), POST, Mode.LEVEL, Stage.BASIC, pre))
            .isInstanceOf(NoSuchElementException.class);
        long promotion = assessments.start(fixture.user(), PRE, Mode.PROMOTION, Stage.BASIC, null);
        assertThat(rounds.findById(promotion).orElseThrow().getRunNumber()).isEqualTo(1);

        long revised = importQuestion(fixture.reviewer(), fixture.concept(), fixture.question(), "b");
        long revoked = importQuestion(fixture.reviewer(), fixture.concept(), fixture.question() + "-withdrawn", "c");
        long alternative = importQuestion(fixture.reviewer(), fixture.concept(), fixture.question() + "-alternate", "d");
        bank.revoke(fixture.reviewer(), revoked);
        assertThat(questions.findApprovedCandidates(post, fixture.user(), fixture.concept(), null, PageRequest.of(0, 20)))
            .extracting(QuestionVersion::getId).containsExactly(alternative);
        assertThatThrownBy(() -> issue(fixture, post, revised)).hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> issue(fixture, post, revoked)).hasRootCauseInstanceOf(IllegalArgumentException.class);
        issue(fixture, post, alternative);
        bank.revoke(fixture.reviewer(), fixture.version());
        assertThat(bank.pinnedGradingPayload(fixture.question(), "a".repeat(64))).contains("secret answer");
        assertThat(answers.findById(answer).orElseThrow().isCorrect()).isNull();
    }

    @Test
    void oldRoundReplaysAndRecordsLegacyTransferWithoutUsingNewParameters() {
        var f = fixture();
        var owner = users.findById(f.user()).orElseThrow();
        var old = BktParameters.forVersion("2.3.0");
        var round = DiagnosisRound.startPre(owner, old.version());
        round.configureAssessment(Mode.LEVEL, Stage.BASIC, 1,
            DiagnosisAssessmentStore.POLICY_VERSION, .3, .3, 0, 123L);
        long roundId = rounds.save(round).getId();
        double prior = .3;
        for (int pos = 1; pos <= 2; pos++) {
            long version = pos == 1 ? f.version() :
                importQuestion(f.reviewer(), f.concept(), f.question() + "-second", "b");
            long itemId = issuing.issue(roundId, f.user(), version, pos, null).getId();
            long answerId = assessments.submit(f.user(), roundId, itemId, "legacy-" + pos, "answer").answerId();
            long attemptId = assessments.beginGrade(f.user(), roundId, answerId, "rules", null).attemptId();
            assessments.recordGrade(f.user(), roundId, answerId, attemptId, CORRECT, "FIXTURE");
            double posterior = BktCalculator.observe(prior, true, old, QuestionType.SHORT_ANSWER, 0);
            prior = pos == 1 ? posterior : posterior + (1 - posterior) * .100;
            var state = states.findByUserIdAndStageOrder(f.user(), 1).orElseThrow();
            assertThat(state.getParameterVersion()).isEqualTo(old.version());
            assertThat(state.getObservedPosterior()).isCloseTo(posterior, within(1e-12));
            assertThat(state.getNextQuestionPrior()).isCloseTo(prior, within(1e-12));
        }
        long newRoundId = start(f);
        var next = rounds.findById(newRoundId).orElseThrow();
        assertThat(next.getParameterVersion()).isEqualTo("2.9.0");
        assertThat(next.getInitialPrior()).isCloseTo(prior, within(1e-12));
    }

    private long start(Fixture fixture) {
        return assessments.start(fixture.user(), PRE, Mode.LEVEL, Stage.BASIC, null);
    }

    private long issue(Fixture fixture, long round, long version) {
        return issuing.issue(round, fixture.user(), version, 1, null).getId();
    }

    private record Fixture(long user, long reviewer, String concept, String question, long version) {}

    private Fixture fixture() {
        String key = UUID.randomUUID().toString();
        long user = users.save(new User(key + "@example.test", "fixture")).getId();
        long reviewer = users.save(new User(key + "-rev@example.test", "fixture")).getId();
        concepts.save(new LearningConcept(key, "Test concept"));
        String question = "fixture-" + key;
        return new Fixture(user, reviewer, key, question, importQuestion(reviewer, key, question, "a"));
    }

    private long importQuestion(long reviewer, String concept, String question, String hashCharacter) {
        var document = mapper.createObjectNode().put("questionId", question).put("conceptId", concept)
            .put("type", "SHORT_ANSWER").put("stageId", "BASIC").put("difficulty", "EASY").put("schemaVersion", "5.0.0")
            .put("stem", "Public question").put("answer", "secret answer").put("APPROVED_CODE", "123456");
        document.putObject("ANSWER_RULE").put("mode", "EXACT");
        when(approved.readVerified(question)).thenReturn(new ApprovedQuestionStore.VerifiedQuestion(document, hashCharacter.repeat(64)));
        return bank.importApproved(reviewer, question);
    }

    private static <T> List<T> parallel(Callable<T> first, Callable<T> second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            var a = executor.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return first.call(); });
            var b = executor.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return second.call(); });
            return List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }
}
