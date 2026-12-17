package com.capstone.backend.learning;

import com.capstone.backend.user.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.Check;
import com.capstone.ai.assessment.AssessmentEngine.Mode;
import com.capstone.ai.assessment.Stage;

@Entity
@Table(name = "learning_diagnosis_rounds", uniqueConstraints =
       {@UniqueConstraint(name = "uk_learning_round_owner", columnNames = {"id", "user_id"}),
        @UniqueConstraint(name = "uk_learning_round_run",
            columnNames = {"user_id", "round_type", "assessment_mode", "stage_id", "run_number"})},
       indexes = @Index(name = "ix_learning_round_user_history", columnList = "user_id,id"))
@Check(constraints = "(round_type = 'PRE' and pre_round_id is null or round_type = 'POST' and pre_round_id is not null)"
       + " and (round_status = 'IN_PROGRESS' and completed_at is null or round_status = 'COMPLETED' and completed_at is not null)")
public class DiagnosisRound {
    public enum Type { PRE, POST }
    public enum Status { IN_PROGRESS, COMPLETED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, insertable = false, updatable = false,
                foreignKey = @ForeignKey(name = "fk_learning_round_user"))
    private User user;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumns(value = {
        @JoinColumn(name = "pre_round_id", referencedColumnName = "id", insertable = false, updatable = false),
        @JoinColumn(name = "user_id", referencedColumnName = "user_id", insertable = false, updatable = false)
    }, foreignKey = @ForeignKey(name = "fk_learning_round_same_owner"))
    private DiagnosisRound preRound;

    @Column(name = "pre_round_id", updatable = false)
    private Long preRoundId;

    @Enumerated(EnumType.STRING)
    @Column(name = "round_type", nullable = false, updatable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(name = "round_status", nullable = false)
    private Status status;

    @Column(nullable = false, length = 64, updatable = false)
    private String parameterVersion;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    private Instant completedAt;

    @Enumerated(EnumType.STRING)
    private Mode assessmentMode;
    @Enumerated(EnumType.STRING)
    private Stage stageId;
    private Integer runNumber;
    @Column(length = 64)
    private String policyVersion;
    private Double initialPosterior;
    private Double initialPrior;
    private Integer initialAnswerCount;
    @Column(name = "selection_seed")
    private Long selectionSeed;

    @Version
    private long rowVersion;

    protected DiagnosisRound() {}

    private DiagnosisRound(User user, DiagnosisRound preRound, String parameterVersion) {
        this.user = Objects.requireNonNull(user);
        this.userId = user.getId();
        this.preRound = preRound;
        this.preRoundId = preRound == null ? null : preRound.getId();
        this.type = preRound == null ? Type.PRE : Type.POST;
        this.parameterVersion = Objects.requireNonNull(parameterVersion);
        this.status = Status.IN_PROGRESS;
        this.startedAt = Instant.now();
    }

    public static DiagnosisRound startPre(User user, String parameterVersion) {
        return new DiagnosisRound(user, null, parameterVersion);
    }

    public static DiagnosisRound startPost(DiagnosisRound preRound, String parameterVersion) {
        if (preRound.getId() == null || preRound.getType() != Type.PRE || preRound.getStatus() != Status.COMPLETED) {
            throw new IllegalArgumentException("Post diagnosis requires a saved, completed pre diagnosis");
        }
        return new DiagnosisRound(preRound.getUser(), preRound, parameterVersion);
    }

    public void complete() {
        requireInProgress();
        this.status = Status.COMPLETED;
        this.completedAt = Instant.now();
    }

    void requireInProgress() {
        if (getStatus() != Status.IN_PROGRESS) {
            throw new IllegalStateException("Diagnosis round is already completed");
        }
    }

    public Long getId() { return id; }
    void configureAssessment(Mode mode, Stage stage, int run, String policy,
                             double posterior, double prior, int answerCount, long seed) {
        assessmentMode = mode;
        stageId = stage;
        runNumber = run;
        policyVersion = policy;
        initialPosterior = posterior;
        initialPrior = prior;
        initialAnswerCount = answerCount;
        selectionSeed = seed;
    }
    public long getSelectionSeed() {
        if (selectionSeed == null) throw new IllegalStateException("missing selection seed");
        return selectionSeed;
    }
    void reseedSelection(long seed) {
        requireInProgress();
        selectionSeed = seed;
    }
    public Mode getAssessmentMode() { return assessmentMode; }
    public Stage getStageId() { return stageId; }
    public Integer getRunNumber() { return runNumber; }
    public String getPolicyVersion() { return policyVersion; }
    double getInitialPosterior() { return initialPosterior; }
    double getInitialPrior() { return initialPrior; }
    int getInitialAnswerCount() { return initialAnswerCount; }
    public User getUser() { return user; }
    public DiagnosisRound getPreRound() { return preRound; }
    public Long getPreRoundId() { return preRoundId; }
    public Type getType() { return type; }
    public Status getStatus() { return status; }
    public String getParameterVersion() { return parameterVersion; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
