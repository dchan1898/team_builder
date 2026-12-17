package com.capstone.ai.bkt;

import com.capstone.ai.assessment.AssessmentEngine;
import com.capstone.ai.assessment.PromotionEngine;
import com.capstone.ai.assessment.Stage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Keeps previous stage states even after promotion. No concept-level P(L) is used. */
public final class StageProgress {
    private final BktParameters params;
    private final Map<Stage, StageKnowledgeState> states = new EnumMap<>(Stage.class);
    private Stage currentStage = Stage.BASIC;

    public StageProgress(BktParameters params) {
        if (params == null) throw new IllegalArgumentException("parameters required");
        this.params = params;
        states.put(currentStage, StageKnowledgeState.initial(currentStage, params));
    }

    public Stage currentStage() { return currentStage; }
    public Map<Stage, StageKnowledgeState> history() { return Map.copyOf(states); }
    public StageKnowledgeState recommendationState() { return states.get(currentStage); }

    public void recordCurrentState(StageKnowledgeState state) {
        if (state == null || state.stage() != currentStage) {
            throw new IllegalArgumentException("can update only current stage");
        }
        if (!state.parameterVersion().equals(params.version())) {
            throw new IllegalArgumentException("parameter version mismatch");
        }
        states.put(currentStage, state);
    }

    /** Caller must provide chronological completed PROMOTION exams, including failures. */
    public boolean promoteIfEligible(List<AssessmentEngine.RunResult> chronologicalRuns) {
        if (currentStage == Stage.ADVANCED) return false;
        // Level qualification is required before passing promotion exams can advance a stage.
        if (!PromotionEngine.eligible(currentStage, AssessmentEngine.Mode.LEVEL, chronologicalRuns)
            || !PromotionEngine.eligible(currentStage, AssessmentEngine.Mode.PROMOTION, chronologicalRuns)) {
            return false;
        }
        currentStage = currentStage.next();
        states.put(currentStage, StageKnowledgeState.initial(currentStage, params));
        return true;
    }
}
