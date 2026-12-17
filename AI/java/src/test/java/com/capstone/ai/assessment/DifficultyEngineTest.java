package com.capstone.ai.assessment;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DifficultyEngineTest {
    private static DifficultyEngine.Step next(DifficultyEngine engine, boolean correct) {
        return engine.recordAnswer(correct).orElseThrow();
    }

    @Test void latestTwoCrossFormerPairBoundariesButNotDifficultyBoundaries() {
        var engine = new DifficultyEngine(Stage.BEGINNER);
        assertTrue(engine.recordAnswer(false).isEmpty());
        assertEquals(DifficultyEngine.Direction.HOLD, next(engine, true).direction());
        var third = next(engine, true);
        assertEquals(DifficultyEngine.Direction.UP, third.direction());
        assertEquals(Difficulty.MEDIUM, third.nextDifficulty());
        assertTrue(engine.recordAnswer(true).isEmpty()); // first MEDIUM
        assertEquals(Difficulty.MEDIUM, engine.currentDifficulty());
        var fifth = next(engine, true);
        assertEquals(Difficulty.HARD, fifth.nextDifficulty());
        assertEquals(2, fifth.consecutiveDirection());
        assertEquals(3, engine.completedPairs());
    }

    @Test void easyAndMediumEachRequireTwoCorrectAnswers() {
        var engine = new DifficultyEngine(Stage.BEGINNER);
        assertTrue(engine.recordAnswer(true).isEmpty());
        assertEquals(Difficulty.MEDIUM, next(engine, true).nextDifficulty());
        assertTrue(engine.recordAnswer(true).isEmpty());
        assertEquals(Difficulty.MEDIUM, engine.currentDifficulty());
        assertEquals(Difficulty.HARD, next(engine, true).nextDifficulty());
    }

    @Test void latestTwoWrongAnswersOnlyLowerDifficultyWithinSameDifficulty() {
        var engine = new DifficultyEngine(Stage.BEGINNER);
        engine.recordAnswer(true);
        next(engine, true);
        engine.recordAnswer(true);
        assertEquals(Difficulty.HARD, next(engine, true).nextDifficulty());
        assertTrue(engine.recordAnswer(false).isEmpty()); // first HARD
        assertEquals(Difficulty.MEDIUM, next(engine, false).nextDifficulty());
        assertTrue(engine.recordAnswer(false).isEmpty()); // first MEDIUM
        assertEquals(Difficulty.MEDIUM, engine.currentDifficulty());
        var eighth = next(engine, false);
        assertEquals(Difficulty.EASY, eighth.nextDifficulty());
        assertEquals(2, eighth.consecutiveDirection());
    }

    @Test void fourCorrectHardQuestionsAreStillRequiredForVeryHard() {
        var engine = new DifficultyEngine(Stage.INTERMEDIATE);
        assertEquals(Difficulty.EASY, engine.currentDifficulty());
        engine.recordAnswer(true);
        assertEquals(Difficulty.MEDIUM, next(engine, true).nextDifficulty());
        assertTrue(engine.recordAnswer(true).isEmpty());
        assertEquals(Difficulty.HARD, next(engine, true).nextDifficulty());
        assertTrue(engine.recordAnswer(true).isEmpty()); // first actual HARD
        assertFalse(engine.pendingVeryHard());
        assertTrue(next(engine, true).pendingVeryHard()); // second actual HARD
        assertEquals(Difficulty.HARD, next(engine, true).nextDifficulty()); // third
        var eighth = next(engine, true); // fourth actual HARD
        assertEquals(Difficulty.VERY_HARD, eighth.nextDifficulty());
        assertFalse(eighth.pendingVeryHard());
    }

    @Test void anyWrongHardAnswerCancelsPreparation() {
        var engine = new DifficultyEngine(Stage.INTERMEDIATE);
        for (int i = 0; i < 6; i++) engine.recordAnswer(true);
        assertTrue(engine.pendingVeryHard());
        var wrong = next(engine, false);
        assertEquals(Difficulty.HARD, wrong.nextDifficulty());
        assertFalse(wrong.pendingVeryHard());
        assertFalse(next(engine, true).pendingVeryHard());
        assertTrue(next(engine, true).pendingVeryHard());
        assertEquals(Difficulty.HARD, next(engine, true).nextDifficulty());
        assertEquals(Difficulty.VERY_HARD, next(engine, true).nextDifficulty());
    }

    @Test void lowerAndUpperBoundTurnOutsideChangesToHold() {
        var engine = new DifficultyEngine(Stage.BASIC);
        engine.recordAnswer(false);
        assertEquals(DifficultyEngine.Direction.HOLD, next(engine, false).direction());
        assertEquals(Difficulty.EASY, engine.currentDifficulty());
        assertEquals(DifficultyEngine.Direction.HOLD, next(engine, true).direction());
        assertEquals(DifficultyEngine.Direction.UP, next(engine, true).direction());
        assertTrue(engine.recordAnswer(true).isEmpty());
        assertEquals(DifficultyEngine.Direction.HOLD, next(engine, true).direction());
        assertEquals(Difficulty.MEDIUM, engine.currentDifficulty());
    }

    @Test void advancedStartsMedium() {
        var engine = new DifficultyEngine(Stage.ADVANCED);
        engine.recordAnswer(false);
        assertEquals(DifficultyEngine.Direction.HOLD, next(engine, false).direction());
        assertEquals(Difficulty.MEDIUM, engine.currentDifficulty());
    }

    @Test void levelTrendUsesLastTwoEligibleRollingDirections() {
        var engine = new DifficultyEngine(Stage.INTERMEDIATE);
        engine.recordAnswer(true);
        assertEquals(DifficultyEngine.Trend.INSUFFICIENT, next(engine, true).recentTrend());
        assertTrue(engine.recordAnswer(true).isEmpty());
        assertEquals(DifficultyEngine.Trend.LARGE_UP, next(engine, true).recentTrend());
        assertTrue(engine.recordAnswer(false).isEmpty());
        assertEquals(DifficultyEngine.Trend.UNCHANGED, next(engine, false).recentTrend());
        assertTrue(engine.recordAnswer(false).isEmpty());
        assertEquals(DifficultyEngine.Trend.SMALL_DOWN, next(engine, true).recentTrend());
        assertEquals(DifficultyEngine.Trend.UNCHANGED, next(engine, false).recentTrend());
    }

    @Test void legacyRoundsRetainDisjointPairs() {
        var engine = new DifficultyEngine(Stage.INTERMEDIATE, true);
        for (int pair = 0; pair < 4; pair++) {
            assertTrue(engine.recordAnswer(true).isEmpty());
            var step = next(engine, true);
            if (pair == 2) assertTrue(step.pendingVeryHard());
        }
        assertEquals(Difficulty.VERY_HARD, engine.currentDifficulty());
        assertEquals(4, engine.completedPairs());
    }

    @Test void legacyCrossDifficultyRoundsRetainPreviousIssuance() {
        var engine = new DifficultyEngine(Stage.BEGINNER, false, true);
        engine.recordAnswer(true);
        assertEquals(Difficulty.MEDIUM, next(engine, true).nextDifficulty());
        assertEquals(Difficulty.HARD, next(engine, true).nextDifficulty());
    }
}
