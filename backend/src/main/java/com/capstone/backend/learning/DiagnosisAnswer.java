package com.capstone.backend.learning;

import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.Length;
import org.hibernate.annotations.Check;

@Entity
@Table(name = "learning_diagnosis_answers", uniqueConstraints = {
    @UniqueConstraint(name = "uk_learning_answer_item", columnNames = "item_id"),
    @UniqueConstraint(name = "uk_learning_answer_sequence", columnNames = {"round_id", "response_order"}),
    @UniqueConstraint(name = "uk_learning_answer_submission", columnNames = {"round_id", "submission_key"})
})
@Check(constraints = "response_order > 0")
public class DiagnosisAnswer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(value = {
        @JoinColumn(name = "item_id", referencedColumnName = "id", nullable = false),
        @JoinColumn(name = "round_id", referencedColumnName = "round_id", nullable = false)
    }, foreignKey = @ForeignKey(name = "fk_learning_answer_item_round"))
    private DiagnosisItem item;

    @Column(name = "response_order", nullable = false)
    private int responseOrder;

    @Column(nullable = false, length = Length.LONG32)
    private String submittedAnswer;

    private Boolean correct;

    @Column(length = 128)
    private byte[] submissionKey;

    @Column(nullable = false)
    private Instant answeredAt;

    protected DiagnosisAnswer() {}

    public DiagnosisAnswer(DiagnosisItem item, int responseOrder, String submittedAnswer, boolean correct) {
        item.getRound().requireInProgress();
        if (responseOrder < 1) {
            throw new IllegalArgumentException("Response order must be positive");
        }
        this.item = item;
        this.responseOrder = responseOrder;
        this.submittedAnswer = submittedAnswer;
        this.correct = correct;
        this.answeredAt = Instant.now();
    }

    public Long getId() { return id; }
    public DiagnosisItem getItem() { return item; }
    public int getResponseOrder() { return responseOrder; }
    public String getSubmittedAnswer() { return submittedAnswer; }
    public Boolean isCorrect() { return correct; }
    public Instant getAnsweredAt() { return answeredAt; }

    static DiagnosisAnswer pending(DiagnosisItem item, int order, String answer, byte[] key) {
        DiagnosisAnswer pending = new DiagnosisAnswer(item, order, answer, false);
        pending.correct = null;
        pending.submissionKey = key.clone();
        return pending;
    }

    void finalizeGrade(boolean verdict) {
        if (correct != null) throw new IllegalStateException("Answer already finalized");
        correct = verdict;
    }
}
