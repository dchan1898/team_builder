package com.capstone.backend.learning;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "learning_diagnosis_results", uniqueConstraints =
       @UniqueConstraint(name = "uk_learning_result_concept", columnNames = {"round_id", "concept_code"}))
@Check(constraints = "evidence_count >= 0 and (estimate is null and deferred = true"
       + " or estimate is not null and estimate >= 0 and estimate <= 1)")
public class DiagnosisConceptResult {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "round_id", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_result_round"))
    private DiagnosisRound round;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "concept_code", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_result_concept"))
    private LearningConcept concept;

    @Column(precision = 17, scale = 16)
    private BigDecimal estimate;

    @Column(name = "evidence_count", nullable = false)
    private int evidenceCount;

    @Column(nullable = false)
    private boolean deferred;

    @ElementCollection
    @Immutable
    @CollectionTable(name = "learning_diagnosis_result_reasons", joinColumns = @JoinColumn(name = "result_id"),
         foreignKey = @ForeignKey(name = "fk_learning_reason_result"),
         uniqueConstraints = @UniqueConstraint(name = "uk_learning_result_reason", columnNames = {"result_id", "reason_code"}))
    @Column(name = "reason_code", nullable = false, length = 80)
    private Set<String> reasonCodes = new HashSet<>();

    protected DiagnosisConceptResult() {}

    public DiagnosisConceptResult(DiagnosisRound round, LearningConcept concept, BigDecimal estimate,
                                  int evidenceCount, boolean deferred, Set<String> reasonCodes) {
        round.requireInProgress();
        if (evidenceCount < 0 || (estimate == null && !deferred)
                || (estimate != null && (estimate.signum() < 0 || estimate.compareTo(BigDecimal.ONE) > 0))) {
            throw new IllegalArgumentException("Invalid diagnosis estimate or evidence count");
        }
        this.round = round;
        this.concept = concept;
        this.estimate = estimate;
        this.evidenceCount = evidenceCount;
        this.deferred = deferred;
        this.reasonCodes.addAll(reasonCodes);
    }

    public Long getId() { return id; }
    public DiagnosisRound getRound() { return round; }
    public LearningConcept getConcept() { return concept; }
    public BigDecimal getEstimate() { return estimate; }
    public int getEvidenceCount() { return evidenceCount; }
    public boolean isDeferred() { return deferred; }
    public Set<String> getReasonCodes() { return Set.copyOf(reasonCodes); }
}
