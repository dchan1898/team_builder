package com.capstone.ai.assessment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Produces question *slots*, not approved questions. An API/DB selector must
 * fill each slot with an approved unused question and audit the RNG seed.
 * The ordered concept IDs must be loaded from specs/concepts.json.
 */
public final class QuestionPlanEngine {
    private QuestionPlanEngine() {}

    /** difficulty is null only for adaptive BASIC/BEGINNER/INTERMEDIATE LEVEL. */
    public record Slot(String conceptId, Difficulty difficulty) {}
    public record Plan(Stage stage, AssessmentEngine.Mode mode, int runNumber,
                       List<Slot> slots) {
        public Plan {
            slots = List.copyOf(slots);
        }
        public int questionCount() { return slots.size(); }
    }

    public static Plan create(Stage stage, AssessmentEngine.Mode mode, int runNumber,
                              List<String> orderedConceptIds, Random rng) {
        if (stage == null || mode == null || orderedConceptIds == null || rng == null
            || runNumber < 1 || orderedConceptIds.isEmpty()) {
            throw new IllegalArgumentException("stage, mode, positive run number, concepts and RNG required");
        }
        String prefix = switch (stage) {
            case BASIC -> "PY-BAS-";
            case BEGINNER -> "PY-BEG-";
            case INTERMEDIATE -> "PY-INT-";
            case ADVANCED -> "PY-ADV-";
        };
        if (orderedConceptIds.stream().anyMatch(id -> id == null || !id.matches(prefix + "[0-9]{2}"))
            || orderedConceptIds.stream().distinct().count() != orderedConceptIds.size()) {
            throw new IllegalArgumentException("concept IDs must uniquely belong to the selected stage");
        }

        AssessmentEngine.Policy policy = AssessmentEngine.policy(stage, mode);
        boolean fixed = AssessmentEngine.usesFixedDifficultyPlan(stage, mode);
        int total = policy.minQuestions() + rng.nextInt(
            policy.maxQuestions() - policy.minQuestions() + 1);
        boolean earlyLevel = mode == AssessmentEngine.Mode.LEVEL && runNumber <= 3;
        List<String> concepts = conceptSequence(orderedConceptIds, total, earlyLevel, rng);
        List<Difficulty> difficulties = fixed ? fixedDifficulties(policy, total, rng) : null;
        List<Slot> slots = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            slots.add(new Slot(concepts.get(i), fixed ? difficulties.get(i) : null));
        }
        if (fixed && !policy.accepts(stage, difficulties)) {
            throw new IllegalStateException("generated plan violates quotas");
        }
        return new Plan(stage, mode, runNumber, slots);
    }

    private static List<String> conceptSequence(List<String> orderedIds, int count,
                                                boolean earlyLevel, Random rng) {
        int size = orderedIds.size();
        int[] perConcept = new int[size];
        for (int i = 0; i < size; i++) perConcept[i] = count / size;
        int remaining = count % size;
        if (earlyLevel) {
            // Earlier concepts receive residual slots in the first three LEVEL runs.
            for (int i = 0; i < remaining; i++) perConcept[i]++;
        } else {
            List<Integer> positions = new ArrayList<>();
            for (int i = 0; i < size; i++) positions.add(i);
            Collections.shuffle(positions, rng);
            for (int i = 0; i < remaining; i++) perConcept[positions.get(i)]++;
        }
        List<String> result = new ArrayList<>(count);
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < perConcept[i]; j++) result.add(orderedIds.get(i));
        }
        if (!earlyLevel) Collections.shuffle(result, rng);
        return result;
    }

    /** Uniformly choose among feasible difficulty quota vectors for the selected total. */
    private static List<Difficulty> fixedDifficulties(AssessmentEngine.Policy policy,
                                                     int count, Random rng) {
        Map<Difficulty, AssessmentEngine.Quota> quotas = policy.quotas();
        List<int[]> feasible = new ArrayList<>();
        int[] candidate = new int[Difficulty.values().length];
        enumerate(Difficulty.values(), 0, count, quotas, candidate, feasible);
        if (feasible.isEmpty()) {
            throw new IllegalStateException("no feasible difficulty distribution");
        }
        int[] chosen = feasible.get(rng.nextInt(feasible.size()));
        List<Difficulty> ordered = new ArrayList<>(count);
        for (Difficulty difficulty : Difficulty.values()) {
            for (int i = 0; i < chosen[difficulty.ordinal()]; i++) ordered.add(difficulty);
        }
        return ordered;
    }

    private static void enumerate(Difficulty[] difficulties, int index, int left,
                                  Map<Difficulty, AssessmentEngine.Quota> quotas,
                                  int[] current, List<int[]> result) {
        if (index == difficulties.length) {
            if (left == 0) result.add(current.clone());
            return;
        }
        AssessmentEngine.Quota quota = quotas.get(difficulties[index]);
        int minimum = quota == null ? 0 : quota.minimum();
        int maximum = quota == null ? 0 : quota.maximum();
        for (int count = minimum; count <= Math.min(maximum, left); count++) {
            current[index] = count;
            enumerate(difficulties, index + 1, left - count, quotas, current, result);
        }
    }
}
