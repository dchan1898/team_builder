package com.capstone.backend.grading;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Trusted, approved question data loaded server-side only. Never accept these fields from students. */
public record GradingQuestion(
    String questionId, String stem, String answer, String mode,
    List<String> requiredKeywords, List<String> requiredEvaluationElements,
    String schemaVersion, Map<String, List<String>> keywordAlternatives
) {
    public GradingQuestion(String questionId, String stem, String answer, String mode,
            List<String> requiredKeywords, List<String> requiredEvaluationElements, String schemaVersion) {
        this(questionId, stem, answer, mode, requiredKeywords, requiredEvaluationElements, schemaVersion, Map.of());
    }

    public GradingQuestion {
        keywordAlternatives = keywordAlternatives.entrySet().stream().collect(
            Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> List.copyOf(e.getValue())));
        for (var entry : keywordAlternatives.entrySet()) {
            if (!"AI_REVIEW".equals(mode) || !requiredKeywords.contains(entry.getKey())
                || entry.getValue().isEmpty() || entry.getValue().stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("invalid keyword alternatives");
            }
        }
        requiredKeywords = List.copyOf(requiredKeywords);
        requiredEvaluationElements = List.copyOf(requiredEvaluationElements);
        if (questionId == null || stem == null || answer == null || schemaVersion == null) {
            throw new IllegalArgumentException("incomplete trusted grading question");
        }
        if (!"EXACT".equals(mode) && !"AI_REVIEW".equals(mode)) {
            throw new IllegalArgumentException("unsupported answer rule mode");
        }
        if ("AI_REVIEW".equals(mode)
            && (requiredKeywords.isEmpty() || requiredEvaluationElements.isEmpty())) {
            throw new IllegalArgumentException("AI_REVIEW requires Excel G/H criteria");
        }
    }
}
