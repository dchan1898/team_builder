package com.capstone.ai.assessment;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Stage-specific run size, score gates and fixed quotas. Actual question selection is separate. */
public final class AssessmentEngine {
    private AssessmentEngine() {}

    public enum Mode { LEVEL, PROMOTION }

    /**
     * Promotion exams and ADVANCED level assessments use fixed difficulty quotas.
     * Other level assessments retain adaptive difficulty selection.
     */
    public static boolean usesFixedDifficultyPlan(Stage stage, Mode mode) {
        if (stage == null || mode == null) throw new IllegalArgumentException("stage/mode required");
        return mode == Mode.PROMOTION || stage == Stage.ADVANCED;
    }

    /** Fixed-plan assessments list question difficulties in nondecreasing order. */
    public static boolean orderedByDifficulty(List<Difficulty> difficulties) {
        if (difficulties == null) return false;
        for (int i = 0; i < difficulties.size(); i++) {
            if (difficulties.get(i) == null) return false;
            if (i > 0 && difficulties.get(i).ordinal() < difficulties.get(i - 1).ordinal()) {
                return false;
            }
        }
        return true;
    }

    public record Quota(int minimum, int maximum) {
        public Quota {
            if (minimum < 0 || maximum < minimum) throw new IllegalArgumentException("invalid quota");
        }
    }

    public record Policy(int minQuestions, int maxQuestions,
                         Integer minimumCorrectPerRun, Double minimumLast3AverageCorrect,
                         Map<Difficulty, Quota> quotas) {
        public Policy {
            if (minQuestions < 1 || maxQuestions < minQuestions) {
                throw new IllegalArgumentException("invalid number of questions");
            }
            if (minimumCorrectPerRun != null && (minimumCorrectPerRun < 0
                || minimumCorrectPerRun > maxQuestions)) {
                throw new IllegalArgumentException("invalid per-run threshold");
            }
            quotas = Map.copyOf(quotas);
        }

        public boolean accepts(Stage stage, List<Difficulty> questions) {
            if (questions == null || questions.size() < minQuestions
                || questions.size() > maxQuestions) return false;
            for (Difficulty difficulty : questions) {
                if (!stage.allows(difficulty)) return false;
            }
            for (Difficulty difficulty : Difficulty.values()) {
                long count = questions.stream().filter(d -> d == difficulty).count();
                Quota quota = quotas.get(difficulty);
                if (quota != null) {
                    if (count < quota.minimum() || count > quota.maximum()) return false;
                } else if (!quotas.isEmpty() && count != 0) {
                    return false;
                }
            }
            return true;
        }
    }

    private static Map<Difficulty, Quota> quotas(Object... entries) {
        Map<Difficulty, Quota> map = new EnumMap<>(Difficulty.class);
        for (int i = 0; i < entries.length; i += 3) {
            map.put((Difficulty) entries[i],
                new Quota((Integer) entries[i + 1], (Integer) entries[i + 2]));
        }
        return map;
    }

    public static Policy policy(Stage stage, Mode mode) {
        if (stage == null || mode == null) throw new IllegalArgumentException("stage/mode required");
        if (stage == Stage.ADVANCED && mode == Mode.PROMOTION) {
            throw new IllegalArgumentException("final stage has no promotion examination");
        }
        return switch (stage) {
            case BASIC -> mode == Mode.LEVEL
                ? new Policy(5, 5, 2, 3.0, Map.of())
                : new Policy(5, 5, 3, 4.0,
                    quotas(Difficulty.EASY, 2, 3, Difficulty.MEDIUM, 2, 3));
            case BEGINNER -> mode == Mode.LEVEL
                ? new Policy(7, 7, 3, 5.0, Map.of())
                : new Policy(10, 10, 5, 7.0,
                    quotas(Difficulty.EASY, 3, 4, Difficulty.MEDIUM, 3, 4,
                        Difficulty.HARD, 2, 3));
            case INTERMEDIATE -> mode == Mode.LEVEL
                ? new Policy(12, 12, 5, 7.0, Map.of())
                : new Policy(15, 15, 10, 12.0,
                    quotas(Difficulty.EASY, 3, 4, Difficulty.MEDIUM, 5, 6,
                        Difficulty.HARD, 4, 5, Difficulty.VERY_HARD, 1, 2));
            case ADVANCED -> new Policy(10, 15, null, null,
                quotas(Difficulty.MEDIUM, 2, 4, Difficulty.HARD, 4, 8,
                    Difficulty.VERY_HARD, 2, 5));
        };
    }

    public record RunResult(Stage stage, Mode mode, List<Difficulty> difficulties,
                            int correctCount, DifficultyEngine.Trend trend,
                            double observedPosterior) {
        public RunResult {
            if (stage == null || mode == null) throw new IllegalArgumentException("stage/mode required");
            if (difficulties == null) throw new IllegalArgumentException("difficulties required");
            difficulties = List.copyOf(difficulties);
            if (usesFixedDifficultyPlan(stage, mode) && !orderedByDifficulty(difficulties)) {
                throw new IllegalArgumentException("fixed-plan exam must be sorted by difficulty");
            }
            if (!policy(stage, mode).accepts(stage, difficulties)) {
                throw new IllegalArgumentException("assessment does not meet count/quota rules");
            }
            if (correctCount < 0 || correctCount > difficulties.size()) {
                throw new IllegalArgumentException("invalid correct count");
            }
            if (trend == null) throw new IllegalArgumentException("trend required");
            if (!Double.isFinite(observedPosterior) || observedPosterior < 0
                || observedPosterior > 1) throw new IllegalArgumentException("invalid P(L)");
        }
    }
}
