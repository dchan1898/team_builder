package com.capstone.ai.assessment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuestionPlanEngineTest {
    private static final List<String> BASIC = List.of("PY-BAS-01", "PY-BAS-02");
    private static final List<String> BEGINNER = List.of(
        "PY-BEG-01", "PY-BEG-02", "PY-BEG-03");
    private static final List<String> INTERMEDIATE = List.of(
        "PY-INT-01", "PY-INT-02", "PY-INT-03");
    private static final List<String> ADVANCED = List.of(
        "PY-ADV-01", "PY-ADV-02");

    private static Map<String, Integer> counts(QuestionPlanEngine.Plan plan) {
        Map<String, Integer> result = new HashMap<>();
        for (var item : plan.slots()) result.merge(item.conceptId(), 1, Integer::sum);
        return result;
    }

    private static List<Difficulty> difficulties(QuestionPlanEngine.Plan plan) {
        return plan.slots().stream().map(QuestionPlanEngine.Slot::difficulty).toList();
    }

    @Test void firstThreeBasicLevelsStartWithThreePrerequisiteAndTwoOperatorQuestions() {
        for (int run = 1; run <= 3; run++) {
            var plan = QuestionPlanEngine.create(Stage.BASIC,
                AssessmentEngine.Mode.LEVEL, run, BASIC, new Random(100 + run));
            assertEquals(5, plan.questionCount());
            assertEquals(List.of("PY-BAS-01", "PY-BAS-01", "PY-BAS-01",
                "PY-BAS-02", "PY-BAS-02"),
                plan.slots().stream().map(QuestionPlanEngine.Slot::conceptId).toList());
            assertTrue(plan.slots().stream().allMatch(s -> s.difficulty() == null));
        }
    }

    @Test void earlyBeginnerAndIntermediateAreBalancedAndOrdered() {
        var beginner = QuestionPlanEngine.create(Stage.BEGINNER,
            AssessmentEngine.Mode.LEVEL, 2, BEGINNER, new Random(2));
        assertEquals(Map.of("PY-BEG-01", 3, "PY-BEG-02", 2, "PY-BEG-03", 2),
            counts(beginner));
        assertEquals("PY-BEG-01", beginner.slots().get(0).conceptId());
        assertEquals("PY-BEG-03", beginner.slots().get(6).conceptId());

        var intermediate = QuestionPlanEngine.create(Stage.INTERMEDIATE,
            AssessmentEngine.Mode.LEVEL, 3, INTERMEDIATE, new Random(3));
        assertEquals(Map.of("PY-INT-01", 4, "PY-INT-02", 4, "PY-INT-03", 4),
            counts(intermediate));
    }

    @Test void levelFromFourthRandomizesConceptOrderAndRemainder() {
        boolean changedOrder = false;
        boolean gaveRemainderToLaterConcept = false;
        var initialOrder = List.of("PY-BAS-01", "PY-BAS-01", "PY-BAS-01",
            "PY-BAS-02", "PY-BAS-02");
        for (int seed = 0; seed < 80; seed++) {
            var plan = QuestionPlanEngine.create(Stage.BASIC,
                AssessmentEngine.Mode.LEVEL, 4, BASIC, new Random(seed));
            var order = plan.slots().stream()
                .map(QuestionPlanEngine.Slot::conceptId).toList();
            var count = counts(plan);
            assertEquals(5, plan.questionCount());
            assertTrue(Math.abs(count.get("PY-BAS-01") - count.get("PY-BAS-02")) <= 1);
            if (!order.equals(initialOrder)) changedOrder = true;
            if (count.get("PY-BAS-02") == 3) gaveRemainderToLaterConcept = true;
        }
        assertTrue(changedOrder);
        assertTrue(gaveRemainderToLaterConcept);
    }

    @Test void promotionConceptOrderingIsRandomEvenOnFirstAttempt() {
        boolean changed = false;
        for (int seed = 1; seed <= 40; seed++) {
            var plan = QuestionPlanEngine.create(Stage.BEGINNER,
                AssessmentEngine.Mode.PROMOTION, 1, BEGINNER, new Random(seed));
            assertEquals(10, plan.questionCount());
            var count = counts(plan);
            int min = count.values().stream().mapToInt(Integer::intValue).min().orElseThrow();
            int max = count.values().stream().mapToInt(Integer::intValue).max().orElseThrow();
            assertTrue(max - min <= 1);
            assertTrue(AssessmentEngine.orderedByDifficulty(difficulties(plan)));
            assertTrue(AssessmentEngine.policy(Stage.BEGINNER,
                AssessmentEngine.Mode.PROMOTION).accepts(Stage.BEGINNER, difficulties(plan)));
            if (!plan.slots().get(0).conceptId().equals("PY-BEG-01")) changed = true;
        }
        assertTrue(changed);
    }

    @Test void advancedLevelRandomizesQuestionCountAndFeasibleQuota() {
        var observedTotals = new java.util.HashSet<Integer>();
        var observedDistributions = new java.util.HashSet<List<Difficulty>>();
        for (int seed = 0; seed < 250; seed++) {
            var plan = QuestionPlanEngine.create(Stage.ADVANCED,
                AssessmentEngine.Mode.LEVEL, 4, ADVANCED, new Random(seed));
            int count = plan.questionCount();
            assertTrue(count >= 10 && count <= 15);
            var ds = difficulties(plan);
            assertEquals(count, ds.size());
            assertTrue(AssessmentEngine.orderedByDifficulty(ds));
            assertTrue(AssessmentEngine.policy(Stage.ADVANCED,
                AssessmentEngine.Mode.LEVEL).accepts(Stage.ADVANCED, ds));
            var concepts = counts(plan);
            assertTrue(Math.abs(concepts.get("PY-ADV-01") -
                concepts.get("PY-ADV-02")) <= 1);
            observedTotals.add(count);
            observedDistributions.add(ds);
        }
        assertEquals(java.util.Set.of(10, 11, 12, 13, 14, 15), observedTotals);
        assertTrue(observedDistributions.size() > 6);
    }

    @Test void advancedEarlyLevelsPrioritizeEarlierConceptForOddCount() {
        boolean witnessedOdd = false;
        for (int seed = 0; seed < 35; seed++) {
            var plan = QuestionPlanEngine.create(Stage.ADVANCED,
                AssessmentEngine.Mode.LEVEL, 1, ADVANCED, new Random(seed));
            var cs = counts(plan);
            if (plan.questionCount() % 2 != 0) {
                witnessedOdd = true;
                assertEquals(cs.get("PY-ADV-02") + 1, cs.get("PY-ADV-01"));
            }
            var orderedConcepts = plan.slots().stream()
                .map(QuestionPlanEngine.Slot::conceptId).toList();
            boolean seenLater = false;
            for (String concept : orderedConcepts) {
                if (concept.equals("PY-ADV-02")) seenLater = true;
                if (seenLater) assertEquals("PY-ADV-02", concept);
            }
        }
        assertTrue(witnessedOdd);
    }

    @Test void seedProducesReproduciblePlanAndInvalidInputsRejected() {
        var a = QuestionPlanEngine.create(Stage.INTERMEDIATE,
            AssessmentEngine.Mode.PROMOTION, 7, INTERMEDIATE, new Random(979));
        var b = QuestionPlanEngine.create(Stage.INTERMEDIATE,
            AssessmentEngine.Mode.PROMOTION, 7, INTERMEDIATE, new Random(979));
        assertEquals(a, b);
        assertThrows(IllegalArgumentException.class,
            () -> QuestionPlanEngine.create(Stage.ADVANCED,
                AssessmentEngine.Mode.PROMOTION, 1, ADVANCED, new Random(1)));
        assertThrows(IllegalArgumentException.class,
            () -> QuestionPlanEngine.create(Stage.BASIC,
                AssessmentEngine.Mode.LEVEL, 0, BASIC, new Random(1)));
        assertThrows(IllegalArgumentException.class,
            () -> QuestionPlanEngine.create(Stage.BASIC,
                AssessmentEngine.Mode.LEVEL, 1, List.of("PY-BEG-01"), new Random(1)));
    }
}
