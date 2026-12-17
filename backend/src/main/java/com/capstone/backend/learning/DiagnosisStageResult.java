package com.capstone.backend.learning;

import com.capstone.ai.assessment.Stage;
import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "learning_diagnosis_stage_results", uniqueConstraints =
    @UniqueConstraint(name = "uk_learning_stage_result", columnNames = {"round_id", "stage_id"}))
public class DiagnosisStageResult {
    public enum Status { AVAILABLE, DEFERRED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "round_id", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_stage_round"))
    private DiagnosisRound round;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Stage stageId;
    private Double observedPosterior;
    private Double nextQuestionPrior;
    @Column(nullable = false)
    private int evidenceCount;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Status status;
    @Column(length = 80)
    private String reasonCode;

    protected DiagnosisStageResult() {}

    DiagnosisStageResult(DiagnosisRound round, Double posterior, Double prior, int count, boolean deferred) {
        this.round = round;
        stageId = round.getStageId();
        observedPosterior = posterior;
        nextQuestionPrior = prior;
        evidenceCount = count;
        status = deferred ? Status.DEFERRED : Status.AVAILABLE;
        reasonCode = deferred ? "NEEDS_REVIEW" : null;
    }

    public Double getObservedPosterior() { return observedPosterior; }
    public Double getNextQuestionPrior() { return nextQuestionPrior; }
    public int getEvidenceCount() { return evidenceCount; }
    public Status getStatus() { return status; }
    public String getReasonCode() { return reasonCode; }
}
