package com.capstone.backend.learning;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

@Repository
public class DiagnosisItemStore {
    private final DiagnosisRoundRepository rounds;
    private final QuestionVersionRepository questions;
    private final DiagnosisItemRepository items;
    private final DiagnosisAnswerRepository answers;

    public DiagnosisItemStore(DiagnosisRoundRepository rounds, QuestionVersionRepository questions,
                              DiagnosisItemRepository items, DiagnosisAnswerRepository answers) {
        this.rounds = rounds;
        this.questions = questions;
        this.items = items;
        this.answers = answers;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DiagnosisItem issue(long roundId, long userId, long versionId, int position, String selectionReason) {
        DiagnosisRound round = rounds.lockOwnedRound(roundId, userId)
            .orElseThrow(() -> new IllegalArgumentException("Diagnosis round is unavailable"));
        round.requireInProgress();
        if (round.getAssessmentMode() != null) {
            if (items.hasUnfinishedItem(roundId)) {
                throw new IllegalStateException("A previous item is unanswered or awaiting grading");
            }
            long count = items.countByRoundId(roundId);
            if (position != count + 1 || position > com.capstone.ai.assessment.AssessmentEngine
                    .policy(round.getStageId(), round.getAssessmentMode()).maxQuestions()) {
                throw new IllegalArgumentException("Invalid assessment item position");
            }
            questions.lockVersion(versionId).orElseThrow(() -> new IllegalArgumentException("Unknown question version"));
        }
        QuestionVersion version = questions.findApprovedCandidates(roundId, userId, null, versionId, PageRequest.of(0, 1))
            .stream().findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Question version is ineligible for this round"));
        if (round.getAssessmentMode() != null) {
            var history = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(roundId, userId);
            DiagnosisAssessmentStore.observe(DiagnosisAssessmentStore.resume(round, history), version, true);
        }
        return items.save(new DiagnosisItem(round, version, position, selectionReason));
    }

    /** Student issuance uses the signed file as authority, not an invented review. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DiagnosisItem issueSigned(long roundId, long userId, long versionId,
                                     int position, String selectionReason, SignedQuestionCatalog signed) {
        DiagnosisRound round = rounds.lockOwnedRound(roundId, userId)
            .orElseThrow(() -> new IllegalArgumentException("Diagnosis round is unavailable"));
        round.requireInProgress();
        if (items.hasUnfinishedItem(roundId)
            || position != items.countByRoundId(roundId) + 1
            || position > com.capstone.ai.assessment.AssessmentEngine
                .policy(round.getStageId(), round.getAssessmentMode()).maxQuestions()) {
            throw new IllegalStateException("Question cannot be issued at this position");
        }
        // The round is locked; QuestionVersion itself is @Immutable and must not be lock-upgraded.
        QuestionVersion version = questions.findById(versionId)
            .orElseThrow(() -> new IllegalArgumentException("Unknown question version"));
        boolean eligible = signed.candidates(roundId, userId, version.getConcept().getCode(),
            com.capstone.ai.assessment.Difficulty.valueOf(version.getDifficulty()))
            .stream().anyMatch(q -> q.getId().equals(versionId));
        if (!eligible) throw new IllegalArgumentException("Question is not a verified, eligible candidate");
        var history = answers.findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(roundId, userId);
        DiagnosisAssessmentStore.observe(DiagnosisAssessmentStore.resume(round, history), version, true);
        return items.save(new DiagnosisItem(round, version, position, selectionReason));
    }
}
