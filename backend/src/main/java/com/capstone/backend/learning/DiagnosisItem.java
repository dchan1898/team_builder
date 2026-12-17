package com.capstone.backend.learning;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "learning_diagnosis_items", uniqueConstraints = {
    @UniqueConstraint(name = "uk_learning_item_question", columnNames = {"round_id", "question_key"}),
    @UniqueConstraint(name = "uk_learning_item_position", columnNames = {"round_id", "item_position"}),
    @UniqueConstraint(name = "uk_learning_item_round", columnNames = {"id", "round_id"})
})
@Check(constraints = "item_position > 0")
public class DiagnosisItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "round_id", nullable = false, insertable = false, updatable = false,
                foreignKey = @ForeignKey(name = "fk_learning_item_diagnosis"))
    private DiagnosisRound round;

    @Column(name = "round_id", nullable = false)
    private Long roundId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumns(value = {
        @JoinColumn(name = "question_version_id", referencedColumnName = "id", nullable = false),
        @JoinColumn(name = "question_key", referencedColumnName = "question_key", nullable = false)
    }, foreignKey = @ForeignKey(name = "fk_learning_item_question_version"))
    private QuestionVersion questionVersion;

    @Column(name = "item_position", nullable = false)
    private int position;

    @Column(length = 128)
    private String selectionReason;
    private Integer rightPosition;

    protected DiagnosisItem() {}

    DiagnosisItem(DiagnosisRound round, QuestionVersion questionVersion, int position, String selectionReason) {
        round.requireInProgress();
        if (position < 1) {
            throw new IllegalArgumentException("Item position must be positive");
        }
        this.round = round;
        this.roundId = round.getId();
        this.questionVersion = questionVersion;
        this.position = position;
        this.selectionReason = selectionReason;
        if (questionVersion.getOptionCount() != null && questionVersion.getOptionCount() > 0) {
            Integer fixed = questionVersion.fixedRightPosition();
            rightPosition = fixed != null ? fixed : java.util.concurrent.ThreadLocalRandom.current()
                .nextInt(1, questionVersion.getOptionCount() + 1);
        }
    }

    public Long getId() { return id; }
    public DiagnosisRound getRound() { return round; }
    public QuestionVersion getQuestionVersion() { return questionVersion; }
    public int getPosition() { return position; }
    public String getSelectionReason() { return selectionReason; }
    Integer rightPosition() { return rightPosition; }
}
