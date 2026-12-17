package com.capstone.backend.learning;

import com.capstone.backend.user.User;
import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "learning_question_reviews",
       indexes = @Index(name = "ix_learning_review_version_id", columnList = "question_version_id,id"))
public class QuestionReview {
    public enum Decision { APPROVED, REJECTED, REVOKED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_version_id", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_review_version"))
    private QuestionVersion questionVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reviewer_id", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_review_reviewer"))
    private User reviewer;

    @Enumerated(EnumType.STRING) @Column(nullable = false)
    private Decision decision;

    @Column(nullable = false)
    private Instant reviewedAt;

    @Column(length = 1000)
    private String note;

    protected QuestionReview() {}

    public QuestionReview(QuestionVersion questionVersion, User reviewer, Decision decision, String note) {
        this.questionVersion = questionVersion;
        this.reviewer = reviewer;
        this.decision = decision;
        this.note = note;
        this.reviewedAt = Instant.now();
    }

    public Long getId() { return id; }
    public QuestionVersion getQuestionVersion() { return questionVersion; }
    public User getReviewer() { return reviewer; }
    public Decision getDecision() { return decision; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getNote() { return note; }
}
