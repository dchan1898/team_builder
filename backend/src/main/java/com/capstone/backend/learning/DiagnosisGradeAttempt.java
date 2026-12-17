package com.capstone.backend.learning;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "learning_diagnosis_grade_attempts", uniqueConstraints =
    @UniqueConstraint(name = "uk_learning_grade_attempt", columnNames = {"answer_id", "attempt_number"}))
public class DiagnosisGradeAttempt {
    public enum Verdict { RUNNING, NEEDS_REVIEW, CORRECT, INCORRECT }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "answer_id", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_grade_answer"))
    private DiagnosisAnswer answer;
    @Column(nullable = false)
    private int attemptNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Verdict verdict;
    @Column(nullable = false, length = 64)
    private String ruleVersion;
    @Column(length = 100)
    private String modelVersion;
    @Column(length = 80)
    private String reasonCode;
    @Column(nullable = false)
    private Instant startedAt;
    private Instant finishedAt;

    protected DiagnosisGradeAttempt() {}

    DiagnosisGradeAttempt(DiagnosisAnswer answer, int number, String ruleVersion, String modelVersion) {
        this.answer = answer;
        this.attemptNumber = number;
        this.ruleVersion = ruleVersion;
        this.modelVersion = modelVersion;
        verdict = Verdict.RUNNING;
        startedAt = Instant.now();
    }

    void finish(Verdict result, String reason) {
        verdict = result;
        reasonCode = reason;
        finishedAt = Instant.now();
    }

    public Long getId() { return id; }
    public int getAttemptNumber() { return attemptNumber; }
    public Verdict getVerdict() { return verdict; }
    public String getReasonCode() { return reasonCode; }
}
