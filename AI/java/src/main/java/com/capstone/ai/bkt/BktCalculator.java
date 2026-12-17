package com.capstone.ai.bkt;

import com.capstone.ai.assessment.QuestionType;

/**
 * Bayesian knowledge tracking by STAGE, not concept.
 * Observation posterior is recorded for recommendations.
 * Learning transition is performed on eligible adjacent two-answer windows.
 */
public final class BktCalculator {
    private BktCalculator() {}

    /** Isolated observation (first answer of a streak). */
    public static double observe(
        double currentPrior, boolean correct, BktParameters params,
        QuestionType type, int optionCount
    ) {
        return observe(currentPrior, correct, params, type, optionCount, 1);
    }

    public static double observe(
        double currentPrior, boolean correct, BktParameters params,
        QuestionType type, int optionCount, int consecutiveAnswers
    ) {
        BktParameters.checkProbability(currentPrior);
        if (params == null) throw new IllegalArgumentException("parameters required");
        if (consecutiveAnswers < 1) throw new IllegalArgumentException("answer streak must be positive");
        double slip = params.pS();
        double guess = params.guess(type, optionCount);
        double numerator = correct
            ? currentPrior * (1 - slip) : currentPrior * slip;
        double denominator = correct
            ? numerator + (1 - currentPrior) * guess
            : numerator + (1 - currentPrior) * (1 - guess);
        if (denominator == 0) {
            throw new IllegalArgumentException("observation has zero probability");
        }
        double bayesPosterior = numerator / denominator;
        if (!params.weightedObservation()) return bayesPosterior;
        // The current model uses the answer streak; historical 2.5.0 uses the prior.
        double weight = params.observationWeight(currentPrior, consecutiveAnswers);
        return currentPrior + weight * (bayesPosterior - currentPrior);
    }

    /** Only historical 2.4.0 rounds scale signed P(T); new rounds use nominal P(T). */
    public static double adjustedPT(double posterior, double nominalPT, BktParameters params) {
        BktParameters.checkProbability(posterior);
        if (!params.signedTransition()) {
            BktParameters.checkProbability(nominalPT);
            return nominalPT;
        }
        checkSignedPT(nominalPT);
        if (!params.scaledTransition() || nominalPT == 0.0) return nominalPT;
        // Positive: 2(1-L), negative: 2L. At L=0.5 both multipliers are 1.
        double ratio = nominalPT > 0 ? 2 * (1 - posterior) : 2 * posterior;
        double adjusted = nominalPT * ratio;
        checkSignedPT(adjusted);
        return adjusted;
    }

    /** Apply the coefficient selected for the round. Negative transfer reduces existing mastery. */
    public static double transition(double posterior, double effectivePT) {
        BktParameters.checkProbability(posterior);
        checkSignedPT(effectivePT);
        return effectivePT < 0
            ? posterior + posterior * effectivePT
            : posterior + (1 - posterior) * effectivePT;
    }

    private static void checkSignedPT(double value) {
        if (!Double.isFinite(value) || value < -1 || value > 1) {
            throw new IllegalArgumentException("signed transition coefficient outside [-1,1]");
        }
    }

    public static String category(double posterior) {
        BktParameters.checkProbability(posterior);
        if (posterior < 0.4) return "하수";
        if (posterior < 0.6) return "중수";
        return "고수";
    }
}
