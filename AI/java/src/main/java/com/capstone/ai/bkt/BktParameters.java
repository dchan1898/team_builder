package com.capstone.ai.bkt;

import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.DifficultyEngine.Direction;
import com.capstone.ai.assessment.QuestionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;

/** BKT parameters are shared by all learning stages in the current specification. */
public record BktParameters(
    double pL0, double basePT, double pS, double writtenGuess, String version
) {
    public BktParameters {
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("parameter version required");
        }
        for (double value : new double[]{pL0, basePT, pS, writtenGuess}) {
            checkProbability(value);
            if (roundParameter(value) != value) {
                throw new IllegalArgumentException("parameters require 0.001 precision");
            }
        }
    }

    public static final String LEGACY_VERSION = "2.3.0";
    public static final String SIGNED_TRANSITION_VERSION = "2.4.0";
    public static final String WEIGHTED_OBSERVATION_VERSION = "2.5.0";
    public static final String STREAK_OBSERVATION_VERSION = "2.6.0";
    public static final String UNIFIED_ANSWER_STREAK_VERSION = "2.7.0";
    public static final String DIFFICULTY_WEIGHTED_PT_VERSION = "2.8.0";
    public static final String HALF_SINGLE_OCCURRENCE_PT_VERSION = "2.9.0";

    public static BktParameters defaults() {
        return new BktParameters(0.300, 0.000, 0.100, 0.100, HALF_SINGLE_OCCURRENCE_PT_VERSION);
    }

    public static BktParameters forVersion(String version) {
        if (HALF_SINGLE_OCCURRENCE_PT_VERSION.equals(version)) return defaults();
        if (DIFFICULTY_WEIGHTED_PT_VERSION.equals(version)) {
            return new BktParameters(0.300, 0.000, 0.100, 0.100, DIFFICULTY_WEIGHTED_PT_VERSION);
        }
        if (UNIFIED_ANSWER_STREAK_VERSION.equals(version)) {
            return new BktParameters(0.300, 0.000, 0.100, 0.100, UNIFIED_ANSWER_STREAK_VERSION);
        }
        if (STREAK_OBSERVATION_VERSION.equals(version)) {
            return new BktParameters(0.300, 0.000, 0.100, 0.100, STREAK_OBSERVATION_VERSION);
        }
        if (WEIGHTED_OBSERVATION_VERSION.equals(version)) {
            return new BktParameters(0.300, 0.000, 0.100, 0.100, WEIGHTED_OBSERVATION_VERSION);
        }
        if (SIGNED_TRANSITION_VERSION.equals(version)) {
            return new BktParameters(0.300, 0.000, 0.100, 0.100, SIGNED_TRANSITION_VERSION);
        }
        if (LEGACY_VERSION.equals(version)) {
            return new BktParameters(0.300, 0.100, 0.100, 0.100, LEGACY_VERSION);
        }
        throw new IllegalArgumentException("Unsupported BKT parameter version");
    }

    public boolean signedTransition() {
        return SIGNED_TRANSITION_VERSION.equals(version) || weightedObservation();
    }

    public boolean weightedObservation() {
        return WEIGHTED_OBSERVATION_VERSION.equals(version) || streakObservation();
    }

    public boolean streakObservation() {
        return STREAK_OBSERVATION_VERSION.equals(version) || unifiedAnswerStreak();
    }

    public boolean unifiedAnswerStreak() {
        return UNIFIED_ANSWER_STREAK_VERSION.equals(version) || difficultyWeightedPT();
    }

    public boolean difficultyWeightedPT() {
        return DIFFICULTY_WEIGHTED_PT_VERSION.equals(version) || halfSingleOccurrencePT();
    }

    public boolean halfSingleOccurrencePT() {
        return HALF_SINGLE_OCCURRENCE_PT_VERSION.equals(version);
    }

    /** Streak includes the current answer; an opposite verdict starts a new streak at one. */
    public double observationWeight(double prior, int consecutiveAnswers) {
        checkProbability(prior);
        if (consecutiveAnswers < 1) throw new IllegalArgumentException("answer streak must be positive");
        if (streakObservation()) {
            return switch (Math.min(consecutiveAnswers, 4)) {
                case 1 -> 0.100;
                case 2 -> 0.117;
                case 3 -> 0.133;
                default -> 0.150;
            };
        }
        return weightedObservation() ? 0.1 * (2 - prior) : 1.0;
    }

    private static double unifiedPT(int consecutive) {
        if (consecutive < 2) return 0.0;
        return switch (Math.min(consecutive, 4)) {
            case 2 -> 0.013;
            case 3 -> 0.027;
            default -> 0.040;
        };
    }

    public boolean scaledTransition() {
        return SIGNED_TRANSITION_VERSION.equals(version);
    }

    public double guess(QuestionType type, int optionCount) {
        if (type == null) throw new IllegalArgumentException("question type required");
        if (type == QuestionType.MULTIPLE_CHOICE) {
            if (optionCount != 3 && optionCount != 5) {
                throw new IllegalArgumentException("only 3 or 5 choices supported");
            }
            return roundParameter(1.0 / optionCount);
        }
        if (type == QuestionType.SHORT_ANSWER) {
            if (optionCount != 0) {
                throw new IllegalArgumentException("short-answer question has no choices");
            }
            // The code-output prompt is also SHORT_ANSWER; P(G) remains 0.100.
            return writtenGuess;
        }
        throw new IllegalArgumentException("unsupported question type");
    }

    /** Nominal signed P(T) by consecutive direction decisions; legacy versions retain multipliers. */
    public double transition(Direction direction, int consecutive) {
        if (direction == null) throw new IllegalArgumentException("direction required");
        if (consecutive < 0) throw new IllegalArgumentException("negative streak");
        if (signedTransition()) {
            if (direction == Direction.HOLD || consecutive < 2) return 0.0;
            double magnitude = streakObservation() ? unifiedPT(consecutive) : switch (Math.min(consecutive, 5)) {
                case 2 -> 0.010;
                case 3 -> 0.020;
                case 4 -> 0.030;
                default -> 0.040;
            };
            return direction == Direction.DOWN ? -magnitude : magnitude;
        }
        double multiplier = 1;
        if (direction != Direction.HOLD && consecutive >= 2) {
            int capped = Math.min(consecutive, 5);
            multiplier = switch (direction) {
                case UP -> switch (capped) {
                    case 2 -> 1.15;
                    case 3 -> 1.30;
                    case 4 -> 1.40;
                    default -> 1.50;
                };
                case DOWN -> switch (capped) {
                    case 2 -> 0.85;
                    case 3 -> 0.70;
                    case 4 -> 0.60;
                    default -> 0.50;
                };
                case HOLD -> 1;
            };
        }
        return roundParameter(basePT * multiplier);
    }

    /**
     * Current assessments all use question-level consecutive correctness/wrongness
     * (historical versions use it for fixed-plan exams). The streak continues across difficulty
     * boundaries. AssessmentSession selects transfer timing by assessment policy.
     */
    public double transitionForAnswerStreak(boolean correct, int consecutive) {
        if (consecutive < 1) throw new IllegalArgumentException("answer streak must be positive");
        if (difficultyWeightedPT()) {
            throw new IllegalArgumentException("presented difficulties required for this BKT version");
        }
        if (signedTransition()) {
            if (consecutive == 1) return 0.0;
            double magnitude = streakObservation() ? unifiedPT(consecutive)
                : consecutive == 2 ? 0.015 : consecutive == 3 ? 0.025 : 0.040;
            return correct ? magnitude : -magnitude;
        }
        double multiplier = 1.0;
        if (consecutive >= 4) {
            multiplier = correct ? 1.20 : 0.80;
        } else if (consecutive == 3) {
            multiplier = correct ? 1.15 : 0.85;
        } else if (consecutive == 2) {
            multiplier = correct ? 1.10 : 0.90;
        }
        return roundParameter(basePT * multiplier);
    }

    /** Current streak only, including the current answered question. */
    public double transitionForAnswerStreak(boolean correct, List<Difficulty> streakDifficulties) {
        if (streakDifficulties == null || streakDifficulties.isEmpty()
                || streakDifficulties.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("nonempty difficulty streak required");
        }
        int total = streakDifficulties.size();
        if (!difficultyWeightedPT()) return transitionForAnswerStreak(correct, total);
        if (total == 1) return 0.0;

        var counts = new EnumMap<Difficulty, Integer>(Difficulty.class);
        for (Difficulty difficulty : streakDifficulties) {
            counts.merge(difficulty, 1, Integer::sum);
        }

        // Integer half-thousandths preserve the exact table and singleton half values.
        // A whole streak of one has already returned zero above.
        long weightedHalfThousandths = 0;
        for (var entry : counts.entrySet()) {
            int count = entry.getValue();
            int factor = halfSingleOccurrencePT() && count == 1 ? 1 : 2;
            weightedHalfThousandths += (long) difficultyPTThousandths(entry.getKey(), correct, count) * count * factor;
        }
        double magnitude = weightedHalfThousandths / (2000.0 * total);
        return correct ? magnitude : -magnitude;
    }

    private static int difficultyPTThousandths(Difficulty difficulty, boolean correct, int count) {
        int[] magnitudes = switch (difficulty) {
            case EASY -> correct ? new int[]{10, 20, 30} : new int[]{17, 33, 50};
            case MEDIUM -> correct ? new int[]{13, 27, 40} : new int[]{15, 30, 45};
            case HARD -> correct ? new int[]{15, 30, 45} : new int[]{13, 27, 40};
            case VERY_HARD -> correct ? new int[]{17, 33, 50} : new int[]{10, 20, 30};
        };
        return magnitudes[Math.min(4, Math.max(2, count)) - 2];
    }

    public static double roundParameter(double value) {
        checkProbability(value);
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).doubleValue();
    }

    public static void checkProbability(double value) {
        if (!Double.isFinite(value) || value < 0 || value > 1) {
            throw new IllegalArgumentException("probability outside [0,1]");
        }
    }
}
