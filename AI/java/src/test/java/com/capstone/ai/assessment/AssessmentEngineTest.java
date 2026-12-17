package com.capstone.ai.assessment;

import com.capstone.ai.bkt.BktParameters;
import com.capstone.ai.bkt.StageKnowledgeState;
import com.capstone.ai.bkt.StageProgress;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AssessmentEngineTest {
    private static List<Difficulty> basicPromotionQuestions() {
        return List.of(Difficulty.EASY, Difficulty.EASY, Difficulty.EASY,
            Difficulty.MEDIUM, Difficulty.MEDIUM);
    }

    private static AssessmentEngine.RunResult basicPromotion(int correct) {
        return new AssessmentEngine.RunResult(Stage.BASIC,
            AssessmentEngine.Mode.PROMOTION, basicPromotionQuestions(), correct,
            DifficultyEngine.Trend.INSUFFICIENT, 0.7);
    }

    private static AssessmentEngine.RunResult basicLevel(int correct) {
        return new AssessmentEngine.RunResult(Stage.BASIC,
            AssessmentEngine.Mode.LEVEL, List.of(Difficulty.EASY, Difficulty.EASY,
                Difficulty.MEDIUM, Difficulty.MEDIUM, Difficulty.MEDIUM), correct,
            DifficultyEngine.Trend.SMALL_UP, 0.5);
    }

    @Test void fixedPolicyCountsAndPromotionQuotas() {
        assertEquals(5, AssessmentEngine.policy(Stage.BASIC,
            AssessmentEngine.Mode.LEVEL).minQuestions());
        assertEquals(7, AssessmentEngine.policy(Stage.BEGINNER,
            AssessmentEngine.Mode.LEVEL).maxQuestions());
        assertEquals(12, AssessmentEngine.policy(Stage.INTERMEDIATE,
            AssessmentEngine.Mode.LEVEL).maxQuestions());
        assertEquals(15, AssessmentEngine.policy(Stage.INTERMEDIATE,
            AssessmentEngine.Mode.PROMOTION).maxQuestions());
        assertTrue(AssessmentEngine.policy(Stage.BASIC,
            AssessmentEngine.Mode.PROMOTION).accepts(Stage.BASIC, basicPromotionQuestions()));
        assertFalse(AssessmentEngine.policy(Stage.BASIC,
            AssessmentEngine.Mode.PROMOTION).accepts(Stage.BASIC, List.of(
                Difficulty.EASY, Difficulty.EASY, Difficulty.EASY,
                Difficulty.EASY, Difficulty.MEDIUM)));
    }

    @Test void intermediatePromotionQuotaSupportsFifteenQuestions() {
        var list = new ArrayList<Difficulty>();
        for (int i = 0; i < 3; i++) list.add(Difficulty.EASY);
        for (int i = 0; i < 5; i++) list.add(Difficulty.MEDIUM);
        for (int i = 0; i < 5; i++) list.add(Difficulty.HARD);
        for (int i = 0; i < 2; i++) list.add(Difficulty.VERY_HARD);
        assertTrue(AssessmentEngine.policy(Stage.INTERMEDIATE,
            AssessmentEngine.Mode.PROMOTION).accepts(Stage.INTERMEDIATE, list));
    }

    @Test void promotionRunResultsRequireAscendingDifficulty() {
        var unsorted = List.of(Difficulty.MEDIUM, Difficulty.EASY,
            Difficulty.EASY, Difficulty.EASY, Difficulty.MEDIUM);
        assertFalse(AssessmentEngine.orderedByDifficulty(unsorted));
        assertTrue(AssessmentEngine.orderedByDifficulty(basicPromotionQuestions()));
        assertThrows(IllegalArgumentException.class,
            () -> new AssessmentEngine.RunResult(Stage.BASIC,
                AssessmentEngine.Mode.PROMOTION, unsorted, 4,
                DifficultyEngine.Trend.INSUFFICIENT, 0.6));
    }

    @Test void advancedAssessmentUsesRangeAndRequiredDistribution() {
        var list = new ArrayList<Difficulty>();
        for (int i = 0; i < 3; i++) list.add(Difficulty.MEDIUM);
        for (int i = 0; i < 6; i++) list.add(Difficulty.HARD);
        for (int i = 0; i < 3; i++) list.add(Difficulty.VERY_HARD);
        assertTrue(AssessmentEngine.policy(Stage.ADVANCED,
            AssessmentEngine.Mode.LEVEL).accepts(Stage.ADVANCED, list));
        assertNull(AssessmentEngine.policy(Stage.ADVANCED,
            AssessmentEngine.Mode.LEVEL).minimumCorrectPerRun());
        assertThrows(IllegalArgumentException.class,
            () -> AssessmentEngine.policy(Stage.ADVANCED, AssessmentEngine.Mode.PROMOTION));
    }

    @Test void advancedLevelHasFixedPlanAndRejectsUnsortedRunResults() {
        assertTrue(AssessmentEngine.usesFixedDifficultyPlan(
            Stage.ADVANCED, AssessmentEngine.Mode.LEVEL));
        assertTrue(AssessmentEngine.usesFixedDifficultyPlan(
            Stage.INTERMEDIATE, AssessmentEngine.Mode.PROMOTION));
        assertFalse(AssessmentEngine.usesFixedDifficultyPlan(
            Stage.INTERMEDIATE, AssessmentEngine.Mode.LEVEL));

        var unsorted = new ArrayList<Difficulty>();
        for (int i = 0; i < 3; i++) unsorted.add(Difficulty.MEDIUM);
        for (int i = 0; i < 4; i++) unsorted.add(Difficulty.HARD);
        for (int i = 0; i < 3; i++) unsorted.add(Difficulty.VERY_HARD);
        unsorted.set(0, Difficulty.VERY_HARD);
        unsorted.set(7, Difficulty.MEDIUM);
        assertFalse(AssessmentEngine.orderedByDifficulty(unsorted));
        assertThrows(IllegalArgumentException.class,
            () -> new AssessmentEngine.RunResult(Stage.ADVANCED,
                AssessmentEngine.Mode.LEVEL, unsorted, 7,
                DifficultyEngine.Trend.INSUFFICIENT, 0.6));
    }

    @Test void consecutiveWindowsIncludeFailuresAndEarlierQualificationPersists() {
        var runs = List.of(basicPromotion(0), basicPromotion(4),
            basicPromotion(4), basicPromotion(4));
        assertTrue(PromotionEngine.eligible(Stage.BASIC,
            AssessmentEngine.Mode.PROMOTION, runs));
        assertFalse(PromotionEngine.eligible(Stage.BASIC,
            AssessmentEngine.Mode.PROMOTION, runs.subList(0, 3)));
        assertFalse(PromotionEngine.eligible(Stage.BASIC,
            AssessmentEngine.Mode.PROMOTION, runs.subList(1, 2)));
        assertFalse(PromotionEngine.eligible(Stage.ADVANCED,
            AssessmentEngine.Mode.LEVEL, runs));
        assertTrue(PromotionEngine.eligible(Stage.BASIC, AssessmentEngine.Mode.PROMOTION,
            List.of(basicPromotion(4), basicPromotion(4), basicPromotion(4),
                basicPromotion(0), basicPromotion(0), basicPromotion(0))));
        assertTrue(PromotionEngine.eligible(Stage.BASIC, AssessmentEngine.Mode.LEVEL,
            List.of(basicLevel(3), basicLevel(4), basicLevel(3),
                basicLevel(0), basicLevel(0), basicLevel(0))));
        assertFalse(PromotionEngine.eligible(Stage.BASIC, AssessmentEngine.Mode.PROMOTION,
            List.of(basicPromotion(4), basicPromotion(0), basicPromotion(4),
                basicPromotion(0), basicPromotion(4))));
    }

    @Test void promotionInitializesNextStageAndPreservesPreviousState() {
        BktParameters parameters = BktParameters.defaults();
        StageProgress progress = new StageProgress(parameters);
        assertFalse(progress.promoteIfEligible(List.of(
            basicPromotion(4), basicPromotion(4), basicPromotion(5))));
        progress.recordCurrentState(new StageKnowledgeState(
            Stage.BASIC, 0.8, 0.82, 15, parameters.version()));
        var approvedRuns = List.of(
            basicLevel(3), basicLevel(4), basicLevel(3),
            basicPromotion(4), basicPromotion(4), basicPromotion(5));
        assertTrue(progress.promoteIfEligible(approvedRuns));
        assertEquals(Stage.BEGINNER, progress.currentStage());
        assertEquals(0.3, progress.recommendationState().observedPosterior(), 1e-12);
        assertEquals(0.8, progress.history().get(Stage.BASIC).observedPosterior(), 1e-12);
        assertFalse(progress.promoteIfEligible(List.of(basicPromotion(4))));
    }
}
