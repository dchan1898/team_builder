package com.capstone.backend.learning;

import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.QuestionType;
import com.capstone.ai.assessment.Stage;
import com.capstone.backend.grading.ApprovedQuestionStore;
import com.capstone.backend.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class DiagnosisQuestionBank {
    private final ApprovedQuestionStore approved;
    private final QuestionVersionRepository questions;
    private final QuestionReviewRepository reviews;
    private final LearningConceptRepository concepts;
    private final UserRepository users;
    private final DiagnosisItemRepository items;
    private final DiagnosisRoundRepository rounds;
    private final ObjectMapper mapper;

    public DiagnosisQuestionBank(ApprovedQuestionStore approved, QuestionVersionRepository questions,
            QuestionReviewRepository reviews, LearningConceptRepository concepts, UserRepository users,
            DiagnosisItemRepository items, DiagnosisRoundRepository rounds, ObjectMapper mapper) {
        this.approved = approved;
        this.questions = questions;
        this.reviews = reviews;
        this.concepts = concepts;
        this.users = users;
        this.items = items;
        this.rounds = rounds;
        this.mapper = mapper;
    }

    // Administrative entry point. A caller must separately authorize the reviewer.
    public long importApproved(long reviewerId, String questionId) {
        var verified = approved.readVerified(questionId);
        JsonNode q = verified.document();
        var reviewer = users.findById(reviewerId).orElseThrow();
        var concept = concepts.lockConcept(q.path("conceptId").asText()).orElseThrow();
        var existing = questions.findByQuestionKeyAndContentSha256(questionId, verified.contentSha256());
        if (existing.isPresent()) return existing.get().getId();
        var type = QuestionType.valueOf(q.path("type").asText());
        int optionCount = switch (type) {
            case SHORT_ANSWER -> 0;
            case MULTIPLE_CHOICE -> switch (q.path("multipleChoiceKind").asText()) {
                case "THREE_CHOICE" -> 3;
                case "FIVE_CHOICE" -> 5;
                default -> throw new IllegalArgumentException("Unknown approved choice type");
            };
        };
        Integer rightPosition = null;
        if (type == QuestionType.MULTIPLE_CHOICE) {
            JsonNode placement = q.path("optionPlacement");
            if ("DIRECT".equals(placement.path("mode").asText())) {
                rightPosition = placement.path("rightPosition").asInt(0);
                if (rightPosition < 1 || rightPosition > optionCount) {
                    throw new IllegalArgumentException("Invalid approved choice position");
                }
            } else if (!"RANDOM".equals(placement.path("mode").asText())) {
                throw new IllegalArgumentException("Invalid approved choice placement mode");
            }
        }
        var version = new QuestionVersion(questionId, verified.contentSha256(), concept,
            Difficulty.valueOf(q.path("difficulty").asText()).name(), q.path("equivalenceGroupId").asText(null),
            q.path("stem").asText(), q.path("answer").asText(), q.path("explanation").asText(null));
        // Keep the grading payload server-only. The original JSON and ledger remain the approval authority.
        version.pinApprovedContent(Stage.valueOf(q.path("stageId").asText()), type, optionCount, rightPosition,
            q.path("schemaVersion").asText(), q.toString());
        questions.save(version);
        reviews.save(new QuestionReview(version, reviewer, QuestionReview.Decision.APPROVED, "Verified signed question"));
        return version.getId();
    }

    public void revoke(long reviewerId, long versionId) {
        var version = questions.lockVersion(versionId).orElseThrow();
        var reviewer = users.findById(reviewerId).orElseThrow();
        reviews.save(new QuestionReview(version, reviewer, QuestionReview.Decision.REVOKED, "Withdrawn from new issuance"));
    }

    // Internal grading lookup, including a pinned version since withdrawn from new issuance.
    @Transactional(readOnly = true)
    public String pinnedGradingPayload(String questionId, String contentSha256) {
        return questions.findByQuestionKeyAndContentSha256(questionId, contentSha256)
            .orElseThrow().getApprovedPayload();
    }

    public record StudentQuestion(long itemId, String questionId, String conceptId,
                                  String difficulty, String type, String stem,
                                  String code, List<String> choices) {}

    @Transactional(readOnly = true)
    public StudentQuestion studentQuestion(long userId, long roundId, long itemId) {
        rounds.findByIdAndUserId(roundId, userId).orElseThrow();
        DiagnosisItem item = items.findByIdAndRoundId(itemId, roundId).orElseThrow();
        QuestionVersion version = item.getQuestionVersion();
        try {
            JsonNode q = mapper.readTree(version.getApprovedPayload());
            List<String> choices = new ArrayList<>();
            if (version.getQuestionType() == QuestionType.MULTIPLE_CHOICE) {
                JsonNode options = q.path("options");
                int rightPosition = item.rightPosition();
                if (rightPosition < 1 || rightPosition > version.getOptionCount()) {
                    throw new IllegalStateException("Invalid approved choice placement");
                }
                for (int i = 1; i < version.getOptionCount(); i++) {
                    choices.add(options.path("WRONG_ANS_" + i).asText());
                }
                choices.add(rightPosition - 1, options.path("RIGHT").asText());
            }
            return new StudentQuestion(itemId, version.getQuestionKey(), version.getConcept().getCode(),
                version.getDifficulty(), version.getQuestionType().name(), version.getPrompt(),
                q.path("code").asText(null), List.copyOf(choices));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Invalid pinned question payload", ex);
        }
    }
}
