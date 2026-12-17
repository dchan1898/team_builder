package com.capstone.ai.assessment;

import java.util.List;

/**
 * Unlock once any three consecutive completed runs of the same stage and mode qualify.
 * Failures ARE included in each window; a later failure cannot revoke an earlier unlock.
 */
public final class PromotionEngine {
    private PromotionEngine() {}

    public static boolean eligible(Stage stage, AssessmentEngine.Mode mode,
                                   List<AssessmentEngine.RunResult> chronologicalResults) {
        if (stage == Stage.ADVANCED || chronologicalResults == null) return false;
        AssessmentEngine.Policy policy = AssessmentEngine.policy(stage, mode);
        var relevant = chronologicalResults.stream()
            .filter(r -> r.stage() == stage && r.mode() == mode)
            .toList();
        for (int end = 3; end <= relevant.size(); end++) {
            var window = relevant.subList(end - 3, end);
            if (window.stream().anyMatch(r -> r.correctCount() < policy.minimumCorrectPerRun())) {
                continue;
            }
            double average = window.stream().mapToInt(AssessmentEngine.RunResult::correctCount)
                .average().orElse(0);
            if (average >= policy.minimumLast3AverageCorrect()) return true;
        }
        return false;
    }
}
