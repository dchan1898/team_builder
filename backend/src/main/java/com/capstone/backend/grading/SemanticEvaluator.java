package com.capstone.backend.grading;

/** Stages 4-5 only. All provided text, including student responses, is untrusted data. */
public interface SemanticEvaluator {
    record Evaluation(boolean stage4Pass, boolean stage5Pass, boolean uncertain, String reason) {}
    Evaluation evaluate(GradingQuestion question, String studentAnswer) throws Exception;
}
