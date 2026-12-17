package com.capstone.backend.learning;

import com.capstone.backend.user.User;
import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name="learning_observations",uniqueConstraints=@UniqueConstraint(
    columnNames={"user_id","attempt_key","question_id"}))
public class LearningObservation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional=false) @JoinColumn(name="user_id") private User user;
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "answer_id", unique = true, foreignKey = @ForeignKey(name = "fk_learning_observation_answer"))
    private DiagnosisAnswer answer;
    @Column(name="attempt_key",nullable=false) private String attemptKey;
    @Column(name="question_id",nullable=false) private String questionId;
    private int stageOrder;
    private double previousObservedPosterior;
    private double currentObservedPosterior;
    private boolean changed;
    private OffsetDateTime observedAt;
    protected LearningObservation() {}
    LearningObservation(DiagnosisAnswer answer, double previous, double current, boolean changed) {
        this(answer.getItem().getRound().getUser(), "diagnosis-answer:" + answer.getId(),
            answer.getItem().getQuestionVersion().getQuestionKey(),
            answer.getItem().getRound().getStageId().ordinal() + 1, previous, current, changed);
        this.answer = answer;
    }
    public LearningObservation(User user,String attemptKey,String questionId,int stage,
                               double previous,double current,boolean changed) {
        this.user=user; this.attemptKey=attemptKey; this.questionId=questionId;
        this.stageOrder=stage; this.previousObservedPosterior=previous;
        this.currentObservedPosterior=current; this.changed=changed;
        this.observedAt=OffsetDateTime.now();
    }
}
