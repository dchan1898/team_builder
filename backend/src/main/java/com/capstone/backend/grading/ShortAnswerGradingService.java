package com.capstone.backend.grading;

import org.springframework.stereotype.Service;

/** Exactly the six grading steps agreed by the user. */
@Service
public final class ShortAnswerGradingService {
    public record Result(String questionId, String status, int stage,
                         String reason, Boolean bktCorrect, String schemaVersion) {}

    private final SemanticEvaluator evaluator;
    public ShortAnswerGradingService(SemanticEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    /** EXACT and mandatory-keyword failures are local decisions, not paid AI calls. */
    public boolean requiresExternalAi(GradingQuestion question, String answer) {
        return "AI_REVIEW".equals(question.mode())
            && answer != null && !answer.isBlank()
            && !CodeAnswerPolicy.rejects(question, answer)
            && question.requiredKeywords().stream().allMatch(keyword -> matchesKeyword(question, answer, keyword));
    }

    /** Tests use a stub evaluator; the real HTTP adapter requires both environment variables. */
    public boolean externalAiConfigured() {
        return !(evaluator instanceof OpenAiResponsesEvaluator http) || http.isConfigured();
    }

    public Result grade(GradingQuestion question, String answer) {
        if (answer == null || answer.length() > 10000) {
            throw new IllegalArgumentException("answer is required and must be at most 10000 characters");
        }
        String cleaned = answer.strip();
        // Code-format answers must not use Korean identifiers, even if all keywords match.
        if (CodeAnswerPolicy.rejects(question, answer)) {
            return result(question, "INCORRECT", 3, "Korean text in code identifiers");
        }
        // Stage 1: compare the entire submitted answer and canonical reference answer.
        boolean same = cleaned.equals(question.answer().strip());
        // Stage 2: EXACT is a terminal decision, based solely on Excel column G.
        if ("EXACT".equals(question.mode())) {
            return result(question, same ? "CORRECT" : "INCORRECT", 2,
                same ? "exact match" : "exact mismatch");
        }
        // Stage 3: every literal keyword from Excel column G is mandatory.
        for (String keyword : question.requiredKeywords()) {
            if (!matchesKeyword(question, answer, keyword)) {
                return result(question, "INCORRECT", 3, "missing required keyword: " + keyword);
            }
        }
        if (cleaned.isEmpty()) {
            return result(question, "INCORRECT", 3, "empty answer");
        }
        // Stages 4 and 5: one external call, two separate semantic decisions.
        final SemanticEvaluator.Evaluation evaluation;
        try {
            evaluation = evaluator.evaluate(question, answer);
        } catch (Exception ex) {
            // No AI response: NEVER automatically mark CORRECT / INCORRECT or update BKT.
            return result(question, "NEEDS_REVIEW", 4, "external evaluator unavailable");
        }
        if (evaluation == null || evaluation.uncertain()
            || evaluation.reason() == null || evaluation.reason().isBlank()) {
            return result(question, "NEEDS_REVIEW", 4, "invalid or uncertain external verdict");
        }
        if (!evaluation.stage4Pass()) {
            return result(question, "INCORRECT", 4, evaluation.reason());
        }
        if (!evaluation.stage5Pass()) {
            return result(question, "INCORRECT", 5, evaluation.reason());
        }
        // Stage 6 only after every prior gate has passed.
        return result(question, "CORRECT", 6, evaluation.reason());
    }

    private static boolean matchesKeyword(GradingQuestion question, String answer, String keyword) {
        if (answer.contains(keyword)) return true;
        return question.keywordAlternatives().getOrDefault(keyword, java.util.List.of())
            .stream().anyMatch(alternative -> matchesAlternative(answer, alternative));
    }

    private static boolean matchesAlternative(String answer, String alternative) {
        String pattern = switch (alternative) {
            case "( )" -> "\\([^()]*\\)";
            case "' '" -> "'[^'\\r\\n]*'";
            case "\" \"" -> "\"[^\"\\r\\n]*\"";
            default -> null;
        };
        return pattern == null ? answer.contains(alternative)
            : java.util.regex.Pattern.compile(pattern).matcher(answer).find();
    }

    private static Result result(GradingQuestion q, String status, int stage, String reason) {
        Boolean correct = switch (status) {
            case "CORRECT" -> Boolean.TRUE;
            case "INCORRECT" -> Boolean.FALSE;
            default -> null;
        };
        return new Result(q.questionId(), status, stage, reason, correct, q.schemaVersion());
    }
}
