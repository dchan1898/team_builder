package com.capstone.ai.assessment;

import com.capstone.ai.bkt.BktCalculator;
import com.capstone.ai.bkt.BktParameters;
import com.capstone.ai.bkt.StageKnowledgeState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Domain-only evaluator; no DB, API, approval gate or question-bank selection.
 * The caller must supply already approved questions and record immutable attempts.
 */
public final class AssessmentSession {
    public record AnswerResult(
        int answerNumber, double observedPosterior, double nextQuestionPrior,
        boolean pairCompleted, Double appliedPT,
        Difficulty nextLevelDifficulty, boolean pendingVeryHard,
        DifficultyEngine.Trend recentTrend, Double nominalPT, int consecutiveAnswers
    ) {}

    private final Stage stage;
    private final AssessmentEngine.Mode mode;
    private final AssessmentEngine.Policy policy;
    private final BktParameters parameters;
    private final DifficultyEngine difficultyEngine;
    private final boolean fixedDifficultyPlan;
    private final boolean legacyPairs;
    private final boolean legacyCrossDifficulty;
    private final List<Difficulty> presented = new ArrayList<>();

    private final int previousAnswerCount;
    private int answered;
    private int correctCount;
    private int unansweredPair;
    private int consecutiveAnswers;
    private Boolean lastAnswerCorrect;
    private DifficultyEngine.Direction previousTransferDirection;
    private int consecutiveTransferDirection;
    private double currentPrior;
    private double lastObservedPosterior;

    public AssessmentSession(StageKnowledgeState previous, AssessmentEngine.Mode mode,
                             BktParameters parameters) {
        this(previous, mode, parameters, false);
    }

    /** Existing persisted rounds retain their original pair policy when replayed. */
    public AssessmentSession(StageKnowledgeState previous, AssessmentEngine.Mode mode,
                             BktParameters parameters, boolean legacyPairs) {
        this(previous, mode, parameters, legacyPairs, false);
    }

    /** Preserve both prior policy versions when replaying already-issued questions. */
    public AssessmentSession(StageKnowledgeState previous, AssessmentEngine.Mode mode,
                             BktParameters parameters, boolean legacyPairs, boolean legacyCrossDifficulty) {
        if (previous == null || mode == null || parameters == null) {
            throw new IllegalArgumentException("state, mode and parameters required");
        }
        if (!previous.parameterVersion().equals(parameters.version())) {
            throw new IllegalArgumentException("parameter version mismatch");
        }
        this.stage = previous.stage();
        this.mode = mode;
        this.parameters = parameters;
        this.policy = AssessmentEngine.policy(stage, mode);
        this.currentPrior = previous.nextQuestionPrior();
        this.lastObservedPosterior = previous.observedPosterior();
        this.previousAnswerCount = previous.answerCount();
        this.fixedDifficultyPlan = AssessmentEngine.usesFixedDifficultyPlan(stage, mode);
        this.legacyPairs = legacyPairs;
        this.legacyCrossDifficulty = legacyCrossDifficulty;
        this.difficultyEngine = fixedDifficultyPlan ? null
            : new DifficultyEngine(stage, legacyPairs, legacyCrossDifficulty);
    }

    public Difficulty nextLevelDifficulty() {
        if (difficultyEngine == null) {
            throw new IllegalStateException("fixed-plan difficulty comes from the quota distribution");
        }
        return difficultyEngine.currentDifficulty();
    }

    public AnswerResult answer(boolean correct, QuestionType type, int optionCount,
                               Difficulty presentedDifficulty) {
        if (answered >= policy.maxQuestions()) {
            throw new IllegalStateException("assessment already reached maximum count");
        }
        if (!stage.allows(presentedDifficulty)) {
            throw new IllegalArgumentException("difficulty not permitted for this stage");
        }
        if (difficultyEngine != null
            && presentedDifficulty != difficultyEngine.currentDifficulty()) {
            throw new IllegalArgumentException("question difficulty differs from adaptive step");
        }
        boolean difficultyChanged = !presented.isEmpty()
            && presentedDifficulty != presented.get(presented.size() - 1);
        boolean newFixedDifficultyGroup = fixedDifficultyPlan && difficultyChanged;
        if (fixedDifficultyPlan && !presented.isEmpty()) {
            Difficulty previousDifficulty = presented.get(presented.size() - 1);
            if (presentedDifficulty.ordinal() < previousDifficulty.ordinal()) {
                throw new IllegalArgumentException(
                    "fixed-plan questions must be arranged from easier to harder");
            }
        }

        Boolean previousCorrect = lastAnswerCorrect;
        int nextAnswerStreak = previousCorrect != null
            && previousCorrect == correct ? consecutiveAnswers + 1 : 1;
        double posterior = BktCalculator.observe(currentPrior, correct,
            parameters, type, optionCount, nextAnswerStreak);
        // Legacy rounds keep their original pairing. Current rounds use adjacent
        // responses for learning transfer regardless of the presented difficulty.
        if (legacyPairs && newFixedDifficultyGroup) unansweredPair = 0;
        consecutiveAnswers = nextAnswerStreak;
        lastAnswerCorrect = correct;
        currentPrior = posterior;
        lastObservedPosterior = posterior;
        answered++;
        if (correct) correctCount++;
        presented.add(presentedDifficulty);
        if (legacyPairs) unansweredPair++;
        Double nominalPT = null;
        Double effectivePT = null;
        boolean completePair = legacyPairs ? unansweredPair == 2
            : answered >= 2 && !(legacyCrossDifficulty && newFixedDifficultyGroup);

        if (difficultyEngine != null) {
            Optional<DifficultyEngine.Step> step = difficultyEngine.recordAnswer(correct);
            if (legacyPairs || legacyCrossDifficulty) {
                if (step.isPresent() != completePair) {
                    throw new IllegalStateException("legacy difficulty and transition windows disagree");
                }
                if (completePair) {
                    DifficultyEngine.Step pair = step.orElseThrow();
                    nominalPT = parameters.transition(pair.direction(), pair.consecutiveDirection());
                }
            } else if (completePair && parameters.unifiedAnswerStreak()) {
                // All assessment types use the current answer streak and its presented difficulties.
                nominalPT = parameters.transitionForAnswerStreak(correct,
                    presented.subList(presented.size() - consecutiveAnswers, presented.size()));
            } else if (completePair) {
                // Historical versions use consecutive rolling-window direction decisions.
                DifficultyEngine.Direction direction = previousCorrect && correct
                    ? DifficultyEngine.Direction.UP
                    : !previousCorrect && !correct ? DifficultyEngine.Direction.DOWN
                    : DifficultyEngine.Direction.HOLD;
                consecutiveTransferDirection = direction == DifficultyEngine.Direction.HOLD ? 0
                    : direction == previousTransferDirection ? consecutiveTransferDirection + 1 : 1;
                previousTransferDirection = direction;
                nominalPT = parameters.transition(direction, consecutiveTransferDirection);
            }
        } else if (completePair) {
            // The same difficulty-weighted rule applies to fixed plans in the current version.
            nominalPT = parameters.transitionForAnswerStreak(correct,
                presented.subList(presented.size() - consecutiveAnswers, presented.size()));
        }
        if (completePair) {
            effectivePT = BktCalculator.adjustedPT(lastObservedPosterior, nominalPT, parameters);
            currentPrior = BktCalculator.transition(lastObservedPosterior, effectivePT);
            if (legacyPairs) unansweredPair = 0;
        }

        return new AnswerResult(answered, lastObservedPosterior, currentPrior,
            completePair, effectivePT,
            difficultyEngine == null ? null : difficultyEngine.currentDifficulty(),
            difficultyEngine != null && difficultyEngine.pendingVeryHard(),
            difficultyEngine == null ? DifficultyEngine.Trend.INSUFFICIENT
                : difficultyEngine.trend(), nominalPT, consecutiveAnswers);
    }

    public StageKnowledgeState snapshot() {
        return new StageKnowledgeState(stage, lastObservedPosterior, currentPrior,
            previousAnswerCount + answered, parameters.version());
    }

    public boolean canFinish() {
        return policy.accepts(stage, presented);
    }

    public AssessmentEngine.RunResult finish() {
        return new AssessmentEngine.RunResult(stage, mode, presented, correctCount,
            difficultyEngine == null ? DifficultyEngine.Trend.INSUFFICIENT
                : difficultyEngine.trend(), lastObservedPosterior);
    }
}
