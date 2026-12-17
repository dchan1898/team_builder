package com.capstone.ai.assessment;

import com.capstone.ai.bkt.BktCalculator;
import com.capstone.ai.bkt.BktParameters;
import com.capstone.ai.bkt.StageKnowledgeState;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AssessmentSessionTest {
    // Preserve regression coverage of the previously persisted BKT version.
    private final BktParameters params = BktParameters.forVersion("2.3.0");

    private AssessmentSession start(Stage stage, AssessmentEngine.Mode mode) {
        return new AssessmentSession(StageKnowledgeState.initial(stage, params), mode, params);
    }

    @Test void transitionOnlyAfterTwoAnswersAndRecommendationUsesPosterior() {
        AssessmentSession s = start(Stage.BASIC, AssessmentEngine.Mode.LEVEL);
        var first = s.answer(true, QuestionType.MULTIPLE_CHOICE, 3, Difficulty.EASY);
        assertFalse(first.pairCompleted());
        assertNull(first.appliedPT());
        assertEquals(first.observedPosterior(), first.nextQuestionPrior(), 1e-12);
        var second = s.answer(true, QuestionType.MULTIPLE_CHOICE, 3, Difficulty.EASY);
        assertTrue(second.pairCompleted());
        assertEquals(0.100, second.appliedPT(), 1e-12);
        assertTrue(second.nextQuestionPrior() > second.observedPosterior());
        assertEquals(second.observedPosterior(), s.snapshot().observedPosterior(), 1e-12);
        assertEquals(second.nextQuestionPrior(), s.snapshot().nextQuestionPrior(), 1e-12);
        assertNotEquals(s.snapshot().observedPosterior(), s.snapshot().nextQuestionPrior());
        assertEquals(Difficulty.MEDIUM, s.nextLevelDifficulty());
    }

    @Test void oddFifthQuestionAlsoUpdatesDirectionAndTransition() {
        AssessmentSession s = start(Stage.BASIC, AssessmentEngine.Mode.LEVEL);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        var last = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertTrue(last.pairCompleted());
        assertEquals(0.100, last.appliedPT(), 1e-12);
        assertTrue(last.nextQuestionPrior() > last.observedPosterior());
        assertEquals(DifficultyEngine.Trend.UNCHANGED, last.recentTrend());
        assertTrue(s.canFinish());
        assertEquals(4, s.finish().correctCount());
    }

    @Test void promotionExamUsesFixedQuotaAndStillUpdatesBkt() {
        AssessmentSession s = start(Stage.BASIC, AssessmentEngine.Mode.PROMOTION);
        for (Difficulty d : List.of(Difficulty.EASY, Difficulty.EASY,
            Difficulty.EASY, Difficulty.MEDIUM, Difficulty.MEDIUM)) {
            s.answer(true, QuestionType.MULTIPLE_CHOICE, 5, d);
        }
        assertTrue(s.canFinish());
        assertEquals(5, s.finish().correctCount());
        assertEquals(5, s.snapshot().answerCount());
        assertTrue(s.snapshot().observedPosterior() > 0.3);
    }

    @Test void promotionTransfersOnEveryAdjacentResponseAcrossDifficultyGroups() {
        // Example: EASY 3 / MEDIUM 3 / HARD 2. This is a partial beginner
        // promotion sequence, before completing the full 10-question run.
        AssessmentSession session = start(Stage.BEGINNER, AssessmentEngine.Mode.PROMOTION);
        var levels = List.of(Difficulty.EASY, Difficulty.EASY, Difficulty.EASY,
            Difficulty.MEDIUM, Difficulty.MEDIUM, Difficulty.MEDIUM,
            Difficulty.HARD, Difficulty.HARD);
        for (int i = 0; i < levels.size(); i++) {
            var result = session.answer(true, QuestionType.MULTIPLE_CHOICE, 5, levels.get(i));
            boolean shouldTransfer = i >= 1;
            assertEquals(shouldTransfer, result.pairCompleted(), "question " + (i + 1));
            if (shouldTransfer) {
                double expected = i == 1 ? 0.110 : i == 2 ? 0.115 : 0.120;
                assertEquals(expected, result.appliedPT(), 1e-12);
                assertTrue(result.nextQuestionPrior() >= result.observedPosterior());
            } else {
                assertNull(result.appliedPT(), "question " + (i + 1));
                assertEquals(result.observedPosterior(), result.nextQuestionPrior(), 1e-12);
            }
        }
        assertEquals(8, session.snapshot().answerCount());
        assertFalse(session.canFinish()); // 8 questions are not the beginner's full 10
    }

    @Test void oddAnswerAndFirstAnswerOfNewDifficultyBothTransfer() {
        AssessmentSession session = start(Stage.BASIC, AssessmentEngine.Mode.PROMOTION);
        var q1 = session.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var q2 = session.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var q3 = session.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertTrue(q2.pairCompleted());
        assertTrue(q3.pairCompleted());
        assertEquals(0.100, q3.appliedPT(), 1e-12);

        var q4 = session.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertTrue(q4.pairCompleted());
        assertEquals(0.100, q4.appliedPT(), 1e-12);
        assertEquals(BktCalculator.transition(q4.observedPosterior(), 0.100), q4.nextQuestionPrior(), 1e-12);
        // The observation uses q3's transitioned prior, even across difficulties.
        assertEquals(BktCalculator.observe(q3.nextQuestionPrior(), true,
            params, QuestionType.SHORT_ANSWER, 0), q4.observedPosterior(), 1e-12);
        var q5 = session.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertTrue(q5.pairCompleted());
        assertEquals(0.110, q5.appliedPT(), 1e-12);
        assertTrue(session.canFinish());
        assertEquals(4, session.finish().correctCount());
    }

    @Test void promotionRejectsDescendingDifficultyBeforeRecordingAnswer() {
        AssessmentSession session = start(Stage.BASIC, AssessmentEngine.Mode.PROMOTION);
        session.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        int before = session.snapshot().answerCount();
        double posterior = session.snapshot().observedPosterior();
        assertThrows(IllegalArgumentException.class,
            () -> session.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY));
        assertEquals(before, session.snapshot().answerCount());
        assertEquals(posterior, session.snapshot().observedPosterior(), 1e-12);
    }

    @Test void questionDifficultyMustMatchLevelEngine() {
        AssessmentSession s = start(Stage.BASIC, AssessmentEngine.Mode.LEVEL);
        assertThrows(IllegalArgumentException.class,
            () -> s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM));
    }

    @Test void secondConsecutivePairUpAppliesAdjustedTransfer() {
        AssessmentSession s = start(Stage.INTERMEDIATE, AssessmentEngine.Mode.LEVEL);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var pair1 = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(0.100, pair1.appliedPT(), 1e-12);
        var third = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(0.115, third.appliedPT(), 1e-12);
        assertEquals(Difficulty.MEDIUM, s.nextLevelDifficulty());
        var fourth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(0.130, fourth.appliedPT(), 1e-12);
        assertEquals(Difficulty.HARD, s.nextLevelDifficulty());
    }

    @Test void advancedLevelUsesFixedQuotaInsteadOfAdaptiveEngine() {
        AssessmentSession s = start(Stage.ADVANCED, AssessmentEngine.Mode.LEVEL);
        assertThrows(IllegalStateException.class, s::nextLevelDifficulty);
        // Fixed quota: MEDIUM 2, HARD 4, VERY_HARD 4, total 10.
        var difficulties = List.of(Difficulty.MEDIUM, Difficulty.MEDIUM,
            Difficulty.HARD, Difficulty.HARD, Difficulty.HARD, Difficulty.HARD,
            Difficulty.VERY_HARD, Difficulty.VERY_HARD, Difficulty.VERY_HARD,
            Difficulty.VERY_HARD);
        for (Difficulty d : difficulties) {
            s.answer(false, QuestionType.MULTIPLE_CHOICE, 5, d);
        }
        assertTrue(s.canFinish());
        assertEquals(difficulties, s.finish().difficulties());
        assertEquals(0, s.finish().correctCount());
        assertEquals(DifficultyEngine.Trend.INSUFFICIENT, s.finish().trend());
    }

    @Test void correctAnswerStreakOfThreeTransfersAcrossDifficultyBoundary() {
        AssessmentSession s = start(Stage.BASIC, AssessmentEngine.Mode.PROMOTION);
        s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var second = s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(0.090, second.appliedPT(), 1e-12); // two incorrect
        var third = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertTrue(third.pairCompleted());
        assertEquals(0.100, third.appliedPT(), 1e-12);
        var fourth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertTrue(fourth.pairCompleted());
        assertEquals(0.110, fourth.appliedPT(), 1e-12);
        var fifth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertTrue(fifth.pairCompleted());
        assertEquals(0.115, fifth.appliedPT(), 1e-12); // three correct across boundary
        assertTrue(s.canFinish());
    }

    @Test void incorrectStreakOfThreeAndAnswerChangeReset() {
        AssessmentSession s = start(Stage.BASIC, AssessmentEngine.Mode.PROMOTION);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var second = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(0.110, second.appliedPT(), 1e-12);
        s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var fourth = s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertTrue(fourth.pairCompleted());
        assertEquals(0.090, fourth.appliedPT(), 1e-12);
        var fifth = s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(0.085, fifth.appliedPT(), 1e-12); // three wrong across boundary
    }

    @Test void advancedLevelFixedPlanUsesSameStreakTransferAsPromotion() {
        AssessmentSession s = start(Stage.ADVANCED, AssessmentEngine.Mode.LEVEL);
        var difficulties = List.of(Difficulty.MEDIUM, Difficulty.MEDIUM,
            Difficulty.MEDIUM, Difficulty.HARD, Difficulty.HARD,
            Difficulty.HARD, Difficulty.HARD, Difficulty.VERY_HARD,
            Difficulty.VERY_HARD, Difficulty.VERY_HARD);
        for (int i = 0; i < difficulties.size(); i++) {
            var result = s.answer(false, QuestionType.MULTIPLE_CHOICE, 5, difficulties.get(i));
            if (i == 1) assertEquals(0.090, result.appliedPT(), 1e-12);
            if (i == 2) assertEquals(0.085, result.appliedPT(), 1e-12);
            if (i >= 3) {
                assertEquals(0.080, result.appliedPT(), 1e-12);
            }
            if (i == 0) {
                assertFalse(result.pairCompleted()); // first answer only
                assertNull(result.appliedPT());
            }
        }
        assertTrue(s.canFinish());
        assertEquals(0, s.finish().correctCount());
        assertThrows(IllegalStateException.class, s::nextLevelDifficulty);
    }

    @Test void advancedLevelRejectsDescendingDifficultyWithoutMutatingState() {
        AssessmentSession s = start(Stage.ADVANCED, AssessmentEngine.Mode.LEVEL);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.HARD);
        var state = s.snapshot();
        assertThrows(IllegalArgumentException.class,
            () -> s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM));
        assertEquals(state, s.snapshot());
    }

    @Test void wrongThenTwoCorrectRaisesFourthQuestionAndTransitionsAfterThird() {
        AssessmentSession s = start(Stage.BEGINNER, AssessmentEngine.Mode.LEVEL);
        var first = s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var second = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var third = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertNull(first.appliedPT());
        assertEquals(0.100, second.appliedPT(), 1e-12);
        assertEquals(0.100, third.appliedPT(), 1e-12);
        assertEquals(BktCalculator.observe(second.nextQuestionPrior(), true,
            params, QuestionType.SHORT_ANSWER, 0), third.observedPosterior(), 1e-12);
        assertEquals(BktCalculator.transition(third.observedPosterior(), 0.100),
            third.nextQuestionPrior(), 1e-12);
        assertEquals(Difficulty.MEDIUM, s.nextLevelDifficulty());
        var fourth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(Difficulty.MEDIUM, fourth.nextLevelDifficulty());
        assertEquals(0.115, fourth.appliedPT(), 1e-12);
        var fifth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(Difficulty.HARD, fifth.nextLevelDifficulty());
        assertEquals(0.130, fifth.appliedPT(), 1e-12);
    }

    @Test void fixedPlanUsesRecentTwoAcrossDifficultyEvenIfFirstWasWrong() {
        var s = start(Stage.BASIC, AssessmentEngine.Mode.PROMOTION);
        s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var second = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var third = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(0.100, second.appliedPT(), 1e-12);
        assertEquals(0.110, third.appliedPT(), 1e-12);
        var fourth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(0.115, fourth.appliedPT(), 1e-12);
        var fifth = s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(0.120, fifth.appliedPT(), 1e-12);
    }

    @Test void legacyRoundsKeepOriginalTransferAndDifficultyReplay() {
        var s = new AssessmentSession(StageKnowledgeState.initial(Stage.BASIC, params),
            AssessmentEngine.Mode.LEVEL, params, true);
        s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertTrue(s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).pairCompleted());
        assertNull(s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).appliedPT());
        assertEquals(Difficulty.EASY, s.nextLevelDifficulty());
        assertEquals(Difficulty.MEDIUM,
            s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).nextLevelDifficulty());
    }

    @Test void learningTransferUsesResultsEvenAtDifficultyBounds() {
        var s = start(Stage.BASIC, AssessmentEngine.Mode.LEVEL);
        assertNull(s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).appliedPT());
        assertEquals(0.100, s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).appliedPT(), 1e-12);
        assertEquals(0.085, s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).appliedPT(), 1e-12);
        assertEquals(0.070, s.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).appliedPT(), 1e-12);
        assertEquals(Difficulty.EASY, s.nextLevelDifficulty());
    }

    @Test void legacyCrossDifficultyPolicyRetainsPreviousTransferTiming() {
        var adaptive = new AssessmentSession(StageKnowledgeState.initial(Stage.BEGINNER, params),
            AssessmentEngine.Mode.LEVEL, params, false, true);
        adaptive.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        adaptive.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var third = adaptive.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM);
        assertEquals(Difficulty.HARD, third.nextLevelDifficulty());
        assertEquals(0.115, third.appliedPT(), 1e-12);
        var fixed = new AssessmentSession(StageKnowledgeState.initial(Stage.BASIC, params),
            AssessmentEngine.Mode.PROMOTION, params, false, true);
        fixed.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        fixed.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertNull(fixed.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM).appliedPT());
    }

    private void assertSignedTransfer(double nominal, AssessmentSession.AnswerResult result) {
        assertEquals(nominal, result.nominalPT(), 1e-12);
        double p = result.observedPosterior();
        double applied = nominal * (nominal < 0 ? 2 * p : 2 * (1 - p));
        assertEquals(applied, result.appliedPT(), 1e-12);
        assertEquals(p + applied * (nominal < 0 ? p : 1 - p),
            result.nextQuestionPrior(), 1e-12);
    }

    @Test void newAdaptivePolicyUsesRollingDirectionStreakRegardlessOfDifficulty() {
        var current = BktParameters.forVersion("2.4.0");
        for (boolean correct : new boolean[]{true, false}) {
            var session = new AssessmentSession(StageKnowledgeState.initial(Stage.INTERMEDIATE, current),
                AssessmentEngine.Mode.LEVEL, current);
            double[] expected = {0, 0, .010, .020, .030, .040, .040};
            for (int i = 0; i < expected.length; i++) {
                var result = session.answer(correct, QuestionType.SHORT_ANSWER, 0, session.nextLevelDifficulty());
                if (i == 0) {
                    assertFalse(result.pairCompleted());
                    assertNull(result.nominalPT());
                    assertNull(result.appliedPT());
                } else {
                    assertTrue(result.pairCompleted());
                    assertSignedTransfer(correct ? expected[i] : -expected[i], result);
                }
            }
            assertSignedTransfer(0, session.answer(!correct, QuestionType.SHORT_ANSWER, 0,
                session.nextLevelDifficulty()));
            assertSignedTransfer(0, session.answer(!correct, QuestionType.SHORT_ANSWER, 0,
                session.nextLevelDifficulty()));
        }
    }

    @Test void newFixedPlanUsesAnswerStreakAcrossDifficultyBoundaries() {
        var current = BktParameters.forVersion("2.4.0");
        for (var stage : List.of(Stage.BEGINNER, Stage.ADVANCED)) {
            var mode = stage == Stage.ADVANCED ? AssessmentEngine.Mode.LEVEL : AssessmentEngine.Mode.PROMOTION;
            for (boolean correct : new boolean[]{true, false}) {
                var session = new AssessmentSession(StageKnowledgeState.initial(stage, current), mode, current);
                var first = stage == Stage.ADVANCED ? Difficulty.MEDIUM : Difficulty.EASY;
                var second = stage == Stage.ADVANCED ? Difficulty.HARD : Difficulty.MEDIUM;
                assertNull(session.answer(correct, QuestionType.SHORT_ANSWER, 0, first).appliedPT());
                assertSignedTransfer(correct ? .015 : -.015,
                    session.answer(correct, QuestionType.SHORT_ANSWER, 0, first));
                assertSignedTransfer(correct ? .025 : -.025,
                    session.answer(correct, QuestionType.SHORT_ANSWER, 0, second));
                assertSignedTransfer(correct ? .040 : -.040,
                    session.answer(correct, QuestionType.SHORT_ANSWER, 0, second));
                assertSignedTransfer(correct ? .040 : -.040,
                    session.answer(correct, QuestionType.SHORT_ANSWER, 0, second));
                assertSignedTransfer(0, session.answer(!correct, QuestionType.SHORT_ANSWER, 0, second));
            }
        }
    }

    @Test void signedTransferRecoversExactlySaturatedStatesWhenOppositeStreakQualifies() {
        var current = BktParameters.forVersion("2.4.0");
        var high = new AssessmentSession(new StageKnowledgeState(Stage.BASIC, 1, 1, 20, current.version()),
            AssessmentEngine.Mode.LEVEL, current);
        high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertSignedTransfer(0, high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY));
        var third = high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(1, third.observedPosterior(), 1e-12);
        assertSignedTransfer(-.010, third);
        assertEquals(.98, third.nextQuestionPrior(), 1e-12);
        assertTrue(high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).observedPosterior() < 1);

        var low = new AssessmentSession(new StageKnowledgeState(Stage.BASIC, 0, 0, 20, current.version()),
            AssessmentEngine.Mode.PROMOTION, current);
        low.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var second = low.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertSignedTransfer(.015, second);
        assertEquals(.03, second.nextQuestionPrior(), 1e-12);
        assertTrue(low.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM).observedPosterior() > 0);
    }

    @Test void weightedObservationAndUnscaledTransferComposeInVersion250Sessions() {
        var current = BktParameters.forVersion("2.5.0");
        for (boolean correct : new boolean[]{true, false}) {
            var session = new AssessmentSession(StageKnowledgeState.initial(Stage.INTERMEDIATE, current),
                AssessmentEngine.Mode.LEVEL, current);
            double prior = .3;
            double[] nominal = {0, 0, .010, .020, .030, .040, .040};
            for (int i = 0; i < nominal.length; i++) {
                double a = prior * (correct ? .9 : .1);
                double raw = a / (a + (1-prior) * (correct ? .1 : .9));
                double posterior = prior + .1 * (2-prior) * (raw-prior);
                double t = correct ? nominal[i] : -nominal[i];
                prior = posterior + t * (correct ? 1-posterior : posterior);
                var result = session.answer(correct, QuestionType.SHORT_ANSWER, 0, session.nextLevelDifficulty());
                assertEquals(posterior, result.observedPosterior(), 1e-12);
                assertEquals(prior, result.nextQuestionPrior(), 1e-12);
                if (i > 0) {
                    assertEquals(t, result.appliedPT(), 1e-12);
                    assertEquals(t, result.nominalPT(), 1e-12);
                } else assertNull(result.appliedPT());
            }
        }
        var high = new AssessmentSession(new StageKnowledgeState(Stage.BASIC, 1, 1, 20, current.version()),
            AssessmentEngine.Mode.LEVEL, current);
        high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var third = high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(.99, third.nextQuestionPrior(), 1e-12);
        assertTrue(high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).observedPosterior() < 1);
        var low = new AssessmentSession(new StageKnowledgeState(Stage.BASIC, 0, 0, 20, current.version()),
            AssessmentEngine.Mode.PROMOTION, current);
        low.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(.015, low.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).nextQuestionPrior(), 1e-12);
        assertTrue(low.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.MEDIUM).observedPosterior() > 0);
    }

    @Test void currentStreakWeightsResetOnOppositeVerdictAndContinueAcrossDifficulty() {
        verifyStreakWeightsAndTransfer(BktParameters.forVersion("2.7.0"), true);
    }

    @Test void version260PreservesItsAdaptiveDirectionStreak() {
        verifyStreakWeightsAndTransfer(BktParameters.forVersion("2.6.0"), false);
    }

    private void verifyStreakWeightsAndTransfer(BktParameters current, boolean unified) {
        for (var stage : List.of(Stage.INTERMEDIATE, Stage.BEGINNER, Stage.ADVANCED)) {
            var mode = stage == Stage.BEGINNER ? AssessmentEngine.Mode.PROMOTION : AssessmentEngine.Mode.LEVEL;
            boolean adaptive = stage == Stage.INTERMEDIATE;
            for (boolean firstCorrect : new boolean[]{true, false}) {
                var s = new AssessmentSession(StageKnowledgeState.initial(stage, current), mode, current);
                boolean[] verdicts = {firstCorrect, firstCorrect, firstCorrect, firstCorrect, firstCorrect,
                    !firstCorrect, !firstCorrect, !firstCorrect, !firstCorrect};
                double prior = .3;
                int streak = 0;
                double[] weights = {.1, .117, .133, .15};
                double[] pt = {0, .013, .027, .04};
                for (int i = 0; i < verdicts.length; i++) {
                    boolean c = verdicts[i];
                    streak = i == 0 || c != verdicts[i-1] ? 1 : streak + 1;
                    double a = prior * (c ? .9 : .1);
                    double raw = a / (a + (1-prior) * (c ? .1 : .9));
                    double posterior = prior + weights[Math.min(streak,4)-1] * (raw-prior);
                    int transferStreak = adaptive && !unified ? Math.max(1, streak-1) : streak;
                    double t = (c ? 1 : -1) * pt[Math.min(transferStreak,4)-1];
                    prior = posterior + t * (t < 0 ? posterior : 1-posterior);
                    Difficulty difficulty = adaptive ? s.nextLevelDifficulty()
                        : stage == Stage.ADVANCED ? (i < 3 ? Difficulty.MEDIUM : Difficulty.HARD)
                        : (i < 3 ? Difficulty.EASY : Difficulty.MEDIUM);
                    var result = s.answer(c, QuestionType.SHORT_ANSWER, 0, difficulty);
                    assertEquals(streak, result.consecutiveAnswers());
                    assertEquals(posterior, result.observedPosterior(), 1e-12);
                    assertEquals(prior, result.nextQuestionPrior(), 1e-12);
                    if (i > 0) assertEquals(t, result.appliedPT(), 1e-12);
                    else assertNull(result.appliedPT());
                }
            }
        }
        var high = new AssessmentSession(new StageKnowledgeState(Stage.BASIC, 1, 1, 20, current.version()),
            AssessmentEngine.Mode.LEVEL, current);
        high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        var second = high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        if (unified) {
            assertEquals(.987, second.nextQuestionPrior(), 1e-12);
            assertTrue(high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).observedPosterior() < 1);
        } else {
            assertEquals(1, second.nextQuestionPrior(), 1e-12);
            assertEquals(.987, high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).nextQuestionPrior(), 1e-12);
            assertTrue(high.answer(false, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY).observedPosterior() < 1);
        }
    }

    @Test void difficultyWeightedTransferUsesCurrentStreakInAllAssessmentModes() {
        verifyDifficultyWeightedTransfer(BktParameters.defaults(), true);
    }

    @Test void version280PreservesFullSingletonBucket() {
        verifyDifficultyWeightedTransfer(BktParameters.forVersion("2.8.0"), false);
    }

    private void verifyDifficultyWeightedTransfer(BktParameters current, boolean halfSingleton) {
        double[][] up = {{.010,.020,.030}, {.013,.027,.040}, {.015,.030,.045}, {.017,.033,.050}};
        double[][] down = {{-.017,-.033,-.050}, {-.015,-.030,-.045}, {-.013,-.027,-.040}, {-.010,-.020,-.030}};
        for (var stage : List.of(Stage.INTERMEDIATE, Stage.BEGINNER, Stage.ADVANCED)) {
            var mode = stage == Stage.BEGINNER ? AssessmentEngine.Mode.PROMOTION : AssessmentEngine.Mode.LEVEL;
            boolean adaptive = stage == Stage.INTERMEDIATE;
            for (boolean firstCorrect : new boolean[]{true, false}) {
                var s = new AssessmentSession(StageKnowledgeState.initial(stage, current), mode, current);
                boolean[] verdicts = {firstCorrect, firstCorrect, firstCorrect, firstCorrect, firstCorrect,
                    !firstCorrect, !firstCorrect, !firstCorrect, !firstCorrect};
                double prior = .3;
                int streak = 0;
                int[] counts = new int[4];
                double[] weights = {.1, .117, .133, .15};
                for (int i = 0; i < verdicts.length; i++) {
                    boolean c = verdicts[i];
                    if (i == 0 || c != verdicts[i-1]) {
                        streak = 0;
                        java.util.Arrays.fill(counts, 0);
                    }
                    streak++;
                    Difficulty difficulty = adaptive ? s.nextLevelDifficulty()
                        : stage == Stage.ADVANCED ? (i < 2 ? Difficulty.MEDIUM : i < 5 ? Difficulty.HARD : Difficulty.VERY_HARD)
                        : (i < 2 ? Difficulty.EASY : i < 5 ? Difficulty.MEDIUM : Difficulty.HARD);
                    counts[difficulty.ordinal()]++;
                    double t = 0;
                    if (streak >= 2) {
                        for (int j = 0; j < counts.length; j++) {
                            int n = counts[j];
                            if (n > 0) t += n * (c ? up : down)[j][Math.min(4,Math.max(2,n))-2]
                                * (halfSingleton && n == 1 ? .5 : 1);
                        }
                        t /= streak;
                    }
                    double a = prior * (c ? .9 : .1);
                    double raw = a / (a + (1-prior) * (c ? .1 : .9));
                    double posterior = prior + weights[Math.min(streak,4)-1] * (raw-prior);
                    prior = posterior + t * (t < 0 ? posterior : 1-posterior);
                    var result = s.answer(c, QuestionType.SHORT_ANSWER, 0, difficulty);
                    assertEquals(streak, result.consecutiveAnswers());
                    assertEquals(posterior, result.observedPosterior(), 1e-12);
                    assertEquals(prior, result.nextQuestionPrior(), 1e-12);
                    if (i > 0) {
                        assertEquals(t, result.appliedPT(), 1e-12);
                        assertEquals(t, result.nominalPT(), 1e-12);
                    } else assertNull(result.appliedPT());
                }
            }
        }
    }

    @Test void cumulativeAnswerCountCarriesBetweenSessions() {
        StageKnowledgeState previous = new StageKnowledgeState(
            Stage.BASIC, 0.51, 0.55, 5, params.version());
        AssessmentSession s = new AssessmentSession(previous, AssessmentEngine.Mode.LEVEL, params);
        s.answer(true, QuestionType.SHORT_ANSWER, 0, Difficulty.EASY);
        assertEquals(6, s.snapshot().answerCount());
    }
}
