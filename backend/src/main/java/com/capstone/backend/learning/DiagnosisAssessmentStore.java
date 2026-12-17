package com.capstone.backend.learning;

import com.capstone.ai.assessment.AssessmentEngine;
import com.capstone.ai.assessment.AssessmentEngine.Mode;
import com.capstone.ai.assessment.AssessmentSession;
import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.Stage;
import com.capstone.ai.bkt.BktCalculator;
import com.capstone.ai.bkt.BktParameters;
import com.capstone.ai.bkt.StageKnowledgeState;
import com.capstone.ai.recommendation.RecommendationEngine;
import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.capstone.backend.learning.DiagnosisGradeAttempt.Verdict;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class DiagnosisAssessmentStore {
    public static final String POLICY_VERSION = "2.4.0";
    private static final String LEGACY_PAIR_POLICY_VERSION = "2.2.0";
    private static final String LEGACY_CROSS_DIFFICULTY_POLICY_VERSION = "2.3.0";
    private static final int MAX_ATTEMPTS = 3;
    private final UserRepository users;
    private final DiagnosisRoundRepository rounds;
    private final DiagnosisItemRepository items;
    private final DiagnosisAnswerRepository answers;
    private final DiagnosisGradeAttemptRepository attempts;
    private final DiagnosisStageResultRepository results;
    private final UserStageStateRepository states;
    private final LearningObservationRepository observations;

    public DiagnosisAssessmentStore(UserRepository users, DiagnosisRoundRepository rounds,
            DiagnosisItemRepository items, DiagnosisAnswerRepository answers,
            DiagnosisGradeAttemptRepository attempts, DiagnosisStageResultRepository results,
            UserStageStateRepository states, LearningObservationRepository observations) {
        this.users = users;
        this.rounds = rounds;
        this.items = items;
        this.answers = answers;
        this.attempts = attempts;
        this.results = results;
        this.states = states;
        this.observations = observations;
    }

    public long start(long userId, DiagnosisRound.Type timing, Mode mode, Stage stage, Long preRoundId) {
        Objects.requireNonNull(timing);
        Objects.requireNonNull(mode);
        AssessmentEngine.policy(Objects.requireNonNull(stage), mode);
        User owner = users.lockById(userId).orElseThrow();
        BktParameters parameters = BktParameters.defaults();
        DiagnosisRound round;
        if (timing == DiagnosisRound.Type.POST) {
            if (mode != Mode.LEVEL || preRoundId == null) throw new IllegalArgumentException("POST requires a PRE LEVEL");
            DiagnosisRound pre = rounds.lockOwnedRound(preRoundId, userId).orElseThrow();
            if (pre.getAssessmentMode() != Mode.LEVEL) throw new IllegalArgumentException("POST requires a PRE LEVEL");
            round = DiagnosisRound.startPost(pre, parameters.version());
        } else {
            if (preRoundId != null) throw new IllegalArgumentException("PRE cannot link another round");
            round = DiagnosisRound.startPre(owner, parameters.version());
        }
        UserStageState state = state(owner, stage, parameters);
        int run = rounds.lastRun(userId, timing, mode, stage) + 1;
        round.configureAssessment(mode, stage, run, POLICY_VERSION, state.getObservedPosterior(),
            state.getNextQuestionPrior(), Math.toIntExact(state.getAnswerCount()),
            java.util.concurrent.ThreadLocalRandom.current().nextLong());
        return rounds.save(round).getId();
    }

    public record Submission(long answerId, Verdict verdict, Boolean correct) {}
    // Internal work item. Never return it from a student-facing controller.
    public record GradeWork(long attemptId, String questionId, String contentSha256,
                            String submittedAnswer, Integer correctChoicePosition) {}

    public Submission submit(long userId, long roundId, long itemId, String submissionKey, String answerText) {
        DiagnosisRound round = lockRound(roundId, userId);
        if (submissionKey == null || !submissionKey.matches("[A-Za-z0-9_.:-]{1,128}")
                || answerText == null || answerText.isBlank() || answerText.length() > 10000) {
            throw new IllegalArgumentException("Invalid submission key or answer");
        }
        byte[] key = submissionKey.getBytes(StandardCharsets.US_ASCII);
        var existing = answers.findByItemRoundIdAndSubmissionKey(roundId, key);
        if (existing.isPresent()) {
            DiagnosisAnswer answer = existing.get();
            if (answer.getItem().getId() != itemId || !answer.getSubmittedAnswer().equals(answerText)) {
                throw new IllegalStateException("Submission key already refers to a different item or answer");
            }
            return submission(answer);
        }
        round.requireInProgress();
        DiagnosisItem item = items.findByIdAndRoundId(itemId, roundId).orElseThrow();
        return submission(answers.save(DiagnosisAnswer.pending(item, item.getPosition(), answerText, key)));
    }

    // Commit this reservation before making an external call. Completion uses the returned attempt ID.
    public GradeWork beginGrade(long userId, long roundId, long answerId, String ruleVersion, String modelVersion) {
        DiagnosisRound round = lockRound(roundId, userId);
        round.requireInProgress();
        DiagnosisAnswer answer = ownedAnswer(round, answerId);
        if (answer.isCorrect() != null || ruleVersion == null || ruleVersion.isBlank()) {
            throw new IllegalStateException("Finalized answer or missing grading rule version");
        }
        var previous = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(answerId);
        if (previous.isPresent() && previous.get().getVerdict() != Verdict.NEEDS_REVIEW) {
            throw new IllegalStateException("An attempt is already running or finalized");
        }
        int number = previous.map(DiagnosisGradeAttempt::getAttemptNumber).orElse(0) + 1;
        if (number > MAX_ATTEMPTS) throw new IllegalStateException("Grading retry limit reached");
        var attempt = attempts.save(new DiagnosisGradeAttempt(answer, number, ruleVersion, modelVersion));
        QuestionVersion question = answer.getItem().getQuestionVersion();
        return new GradeWork(attempt.getId(), question.getQuestionKey(), question.getContentSha256(),
            answer.getSubmittedAnswer(), answer.getItem().rightPosition());
    }

    public Submission recordGrade(long userId, long roundId, long answerId, long attemptId,
                                  Verdict verdict, String reasonCode) {
        Objects.requireNonNull(verdict);
        if (verdict == Verdict.RUNNING) throw new IllegalArgumentException("Expected a completed grading attempt");
        User owner = users.lockById(userId).orElseThrow();
        DiagnosisRound round = lockRound(roundId, userId);
        DiagnosisAnswer answer = ownedAnswer(round, answerId);
        DiagnosisGradeAttempt attempt = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(answerId).orElseThrow();
        if (attempt.getId() != attemptId) throw new IllegalStateException("Stale grading attempt");
        if (attempt.getVerdict() != Verdict.RUNNING) {
            if (attempt.getVerdict() != verdict) throw new IllegalStateException("Attempt has a different saved verdict");
            return submission(answer);
        }
        round.requireInProgress();
        attempt.finish(verdict, reasonCode);
        if (verdict == Verdict.NEEDS_REVIEW) return submission(answer);
        boolean correct = verdict == Verdict.CORRECT;
        QuestionVersion question = answer.getItem().getQuestionVersion();
        var roundUpdate = observe(resume(round, history(round)), question, correct);
        BktParameters params = BktParameters.forVersion(round.getParameterVersion());
        UserStageState state = state(owner, round.getStageId(), params);
        double previous = state.getObservedPosterior();
        double posterior = BktCalculator.observe(state.getNextQuestionPrior(), correct, params,
            question.getQuestionType(), question.getOptionCount(), roundUpdate.consecutiveAnswers());
        // Historical 2.4.0 rounds scale the cumulative state's own posterior.
        // Current rounds apply the same nominal coefficient without scaling.
        double next = roundUpdate.nominalPT() == null ? posterior
            : BktCalculator.transition(posterior,
                BktCalculator.adjustedPT(posterior, roundUpdate.nominalPT(), params));
        boolean changed = RecommendationEngine.changeIncrement(previous, posterior, true) == 1;
        answer.finalizeGrade(correct);
        observations.save(new LearningObservation(answer, previous, posterior, changed));
        state.record(posterior, next, params.version(), changed);
        states.save(state);
        return submission(answer);
    }

    public void finish(long userId, long roundId) {
        DiagnosisRound round = lockRound(roundId, userId);
        round.requireInProgress();
        List<DiagnosisAnswer> history = history(round);
        DiagnosisAnswer pending = history.stream().filter(a -> a.isCorrect() == null).findFirst().orElse(null);
        int evidence = (int) history.stream().filter(a -> a.isCorrect() != null).count();
        AssessmentSession session = resume(round, history);
        if (pending != null) {
            var last = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(pending.getId()).orElseThrow();
            if (last.getVerdict() != Verdict.NEEDS_REVIEW || last.getAttemptNumber() != MAX_ATTEMPTS) {
                throw new IllegalStateException("Answer is still awaiting a grading decision or retry");
            }
            results.save(new DiagnosisStageResult(round, null, null, evidence, true));
        } else {
            if (items.hasUnfinishedItem(roundId) || !session.canFinish()) throw new IllegalStateException("Assessment is incomplete");
            var snapshot = session.snapshot();
            results.save(new DiagnosisStageResult(round, snapshot.observedPosterior(), snapshot.nextQuestionPrior(), evidence, false));
        }
        round.complete();
    }

    static AssessmentSession resume(DiagnosisRound round, List<DiagnosisAnswer> history) {
        BktParameters params;
        try {
            params = BktParameters.forVersion(round.getParameterVersion());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Assessment parameter version unavailable", ex);
        }
        boolean legacyPairs = LEGACY_PAIR_POLICY_VERSION.equals(round.getPolicyVersion());
        boolean legacyCrossDifficulty = LEGACY_CROSS_DIFFICULTY_POLICY_VERSION.equals(round.getPolicyVersion());
        if ((!POLICY_VERSION.equals(round.getPolicyVersion()) && !legacyPairs && !legacyCrossDifficulty)
            || ((legacyPairs || legacyCrossDifficulty) && params.signedTransition())) {
            throw new IllegalStateException("Assessment policy or parameter version unavailable");
        }
        AssessmentSession session = new AssessmentSession(new StageKnowledgeState(round.getStageId(),
            round.getInitialPosterior(), round.getInitialPrior(), round.getInitialAnswerCount(),
            round.getParameterVersion()), round.getAssessmentMode(), params, legacyPairs, legacyCrossDifficulty);
        for (DiagnosisAnswer answer : history) {
            if (answer.isCorrect() != null) observe(session, answer.getItem().getQuestionVersion(), answer.isCorrect());
        }
        return session;
    }

    static AssessmentSession.AnswerResult observe(AssessmentSession session, QuestionVersion question, boolean correct) {
        return session.answer(correct, question.getQuestionType(), question.getOptionCount(),
            Difficulty.valueOf(question.getDifficulty()));
    }

    private DiagnosisRound lockRound(long roundId, long userId) {
        DiagnosisRound round = rounds.lockOwnedRound(roundId, userId).orElseThrow();
        if (round.getAssessmentMode() == null) throw new IllegalStateException("Legacy diagnosis round");
        return round;
    }

    private List<DiagnosisAnswer> history(DiagnosisRound round) {
        return answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(round.getId(), round.getUser().getId());
    }

    private DiagnosisAnswer ownedAnswer(DiagnosisRound round, long answerId) {
        return answers.findByIdAndItemRoundId(answerId, round.getId()).orElseThrow();
    }

    private Submission submission(DiagnosisAnswer answer) {
        Verdict verdict = attempts.findFirstByAnswerIdOrderByAttemptNumberDesc(answer.getId())
            .map(DiagnosisGradeAttempt::getVerdict).orElse(Verdict.RUNNING);
        return new Submission(answer.getId(), verdict, answer.isCorrect());
    }

    private UserStageState state(User owner, Stage stage, BktParameters parameters) {
        int stageOrder = stage.ordinal() + 1;
        UserStageState state = states.findByUserIdAndStageOrder(owner.getId(), stageOrder)
            .orElseGet(() -> new UserStageState(owner, stageOrder, parameters.pL0(), parameters.pL0(), parameters.version()));
        // Carry forward saved probabilities unchanged across supported versions.
        // A finalized answer records the parameter version of its own pinned round.
        if ("fixture-recommendation-v1".equals(state.getParameterVersion())
                && LearningStateService.fixtureReachedStage(owner, observations) >= stageOrder) {
            return state;
        }
        try {
            BktParameters.forVersion(state.getParameterVersion());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Stage parameter version mismatch", ex);
        }
        return state;
    }
}
