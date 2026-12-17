package com.capstone.ai.bkt;

import com.capstone.ai.assessment.Stage;

/**
 * The recommendation must use observedPosterior, NOT nextQuestionPrior.
 * Next-question prior may incorporate the latest pair's learning transition.
 */
public record StageKnowledgeState(
    Stage stage, double observedPosterior, double nextQuestionPrior,
    int answerCount, String parameterVersion
) {
    public StageKnowledgeState {
        if (stage == null) throw new IllegalArgumentException("stage required");
        BktParameters.checkProbability(observedPosterior);
        BktParameters.checkProbability(nextQuestionPrior);
        if (answerCount < 0) throw new IllegalArgumentException("negative answer count");
        if (parameterVersion == null || parameterVersion.isBlank()) {
            throw new IllegalArgumentException("parameter version required");
        }
    }

    public static StageKnowledgeState initial(Stage stage, BktParameters params) {
        return new StageKnowledgeState(stage, params.pL0(), params.pL0(), 0, params.version());
    }
}
