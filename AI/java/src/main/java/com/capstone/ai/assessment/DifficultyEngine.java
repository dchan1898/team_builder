package com.capstone.ai.assessment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * LEVEL assessment only. Compare the latest two answers at the same difficulty.
 * HARD -> VERY_HARD retains the special four consecutive correct HARD answers gate.
 * Legacy policies are available only for replaying already-started rounds.
 */
public final class DifficultyEngine {
    public enum Direction { UP, HOLD, DOWN }
    public enum Trend { INSUFFICIENT, LARGE_UP, SMALL_UP, UNCHANGED, SMALL_DOWN, LARGE_DOWN }

    public record Step(
        Difficulty presentedDifficulty,
        Difficulty nextDifficulty,
        Direction direction,
        boolean pendingVeryHard,
        int consecutiveDirection,
        Trend recentTrend
    ) {}

    private final Stage stage;
    private Difficulty currentDifficulty;
    private boolean pendingVeryHard;
    private final boolean legacyPairs;
    private final boolean legacyCrossDifficulty;
    private int answersInPair;
    private int correctInPair;
    private Boolean previousAnswerCorrect;
    private Difficulty previousPresentedDifficulty;
    private int consecutiveHardCorrect;
    private int consecutiveDirection;
    private Direction previousDirection;
    private final List<Direction> history = new ArrayList<>();

    public DifficultyEngine(Stage stage) {
        this(stage, false);
    }

    DifficultyEngine(Stage stage, boolean legacyPairs) {
        this(stage, legacyPairs, false);
    }

    DifficultyEngine(Stage stage, boolean legacyPairs, boolean legacyCrossDifficulty) {
        if (stage == null) throw new IllegalArgumentException("stage required");
        this.stage = stage;
        this.legacyPairs = legacyPairs;
        this.legacyCrossDifficulty = legacyCrossDifficulty;
        this.currentDifficulty = stage.startingDifficulty();
    }

    public Difficulty currentDifficulty() { return currentDifficulty; }
    public boolean pendingVeryHard() { return pendingVeryHard; }
    public int completedPairs() { return history.size(); }
    public List<Direction> directionHistory() { return List.copyOf(history); }

    /** Compare adjacent responses only when the presented difficulties match. */
    public Optional<Step> recordAnswer(boolean correct) {
        Difficulty presented = currentDifficulty;
        Direction requested;
        if (legacyPairs) {
            answersInPair++;
            if (correct) correctInPair++;
            if (answersInPair == 1) {
                if (pendingVeryHard && !correct) pendingVeryHard = false;
                return Optional.empty();
            }
            requested = correctInPair == 2 ? Direction.UP
                : correctInPair == 0 ? Direction.DOWN : Direction.HOLD;
            answersInPair = 0;
            correctInPair = 0;
        } else {
            consecutiveHardCorrect = presented == Difficulty.HARD && correct
                ? consecutiveHardCorrect + 1 : 0;
            Boolean previous = previousAnswerCorrect;
            Difficulty previousDifficulty = previousPresentedDifficulty;
            previousAnswerCorrect = correct;
            previousPresentedDifficulty = presented;
            if (!correct) pendingVeryHard = false;
            if (previous == null || (!legacyCrossDifficulty && previousDifficulty != presented)) {
                return Optional.empty();
            }
            requested = previous && correct ? Direction.UP
                : !previous && !correct ? Direction.DOWN : Direction.HOLD;
        }
        Direction actual = requested;

        if (requested == Direction.UP) {
            if (currentDifficulty == stage.maximumDifficulty()) {
                actual = Direction.HOLD;
                pendingVeryHard = false;
            } else if (currentDifficulty == Difficulty.HARD
                && stage.allows(Difficulty.VERY_HARD)) {
                if (legacyPairs ? pendingVeryHard : consecutiveHardCorrect >= 4) {
                    currentDifficulty = Difficulty.VERY_HARD;
                    pendingVeryHard = false;
                } else if (legacyPairs || consecutiveHardCorrect >= 2) {
                    // Retain preparation after two correct HARD answers, promotion after four.
                    pendingVeryHard = true;
                } else {
                    // A correct answer at MEDIUM cannot count toward the HARD-only gate.
                    actual = Direction.HOLD;
                    pendingVeryHard = false;
                }
            } else {
                currentDifficulty = currentDifficulty.up();
                pendingVeryHard = false;
            }
        } else if (requested == Direction.DOWN) {
            pendingVeryHard = false;
            if (currentDifficulty == stage.minimumDifficulty()) {
                actual = Direction.HOLD;
            } else {
                currentDifficulty = currentDifficulty.down();
            }
        } else {
            // Any error in the pending HARD pair cancels the pending upgrade.
            pendingVeryHard = false;
        }

        if (actual == Direction.HOLD) {
            consecutiveDirection = 0;
        } else if (actual == previousDirection) {
            consecutiveDirection++;
        } else {
            consecutiveDirection = 1;
        }
        previousDirection = actual;
        history.add(actual);
        return Optional.of(new Step(presented, currentDifficulty, actual,
            pendingVeryHard, consecutiveDirection, trend()));
    }

    /** The latest two completed direction decisions. */
    public Trend trend() {
        if (history.size() < 2) return Trend.INSUFFICIENT;
        Direction previous = history.get(history.size() - 2);
        Direction current = history.get(history.size() - 1);
        if (previous == Direction.UP && current == Direction.UP) return Trend.LARGE_UP;
        if (previous == Direction.DOWN && current == Direction.DOWN) return Trend.LARGE_DOWN;
        if ((previous == Direction.UP && current == Direction.HOLD)
            || (previous == Direction.HOLD && current == Direction.UP)) return Trend.SMALL_UP;
        if ((previous == Direction.DOWN && current == Direction.HOLD)
            || (previous == Direction.HOLD && current == Direction.DOWN)) return Trend.SMALL_DOWN;
        return Trend.UNCHANGED;
    }
}
