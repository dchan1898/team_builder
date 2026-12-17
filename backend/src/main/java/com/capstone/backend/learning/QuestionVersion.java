package com.capstone.backend.learning;

import jakarta.persistence.*;
import org.hibernate.Length;
import org.hibernate.annotations.Immutable;
import com.capstone.ai.assessment.Stage;
import com.capstone.ai.assessment.QuestionType;
import com.fasterxml.jackson.annotation.JsonIgnore;

@Entity
@Immutable
@Table(name = "learning_question_versions", uniqueConstraints = {
    @UniqueConstraint(name = "uk_learning_question_revision", columnNames = {"question_key", "revision"}),
    @UniqueConstraint(name = "uk_learning_question_version_key", columnNames = {"id", "question_key"})
}, indexes = @Index(name = "ix_learning_question_concept", columnList = "concept_code"))
public class QuestionVersion {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_key", nullable = false, length = 80)
    private String questionKey;

    @Column(nullable = false, length = 64)
    private String revision;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "concept_code", nullable = false, foreignKey = @ForeignKey(name = "fk_learning_question_concept"))
    private LearningConcept concept;

    @Column(nullable = false, length = 64)
    private String difficulty;

    @Column(length = 80)
    private String equivalentGroup;

    @Column(nullable = false, length = Length.LONG32)
    private String prompt;

    @Column(nullable = false, length = Length.LONG32)
    private String expectedAnswer;

    @Column(length = Length.LONG32)
    private String explanation;

    @Enumerated(EnumType.STRING)
    private Stage stageId;
    @Enumerated(EnumType.STRING)
    private QuestionType questionType;
    private Integer optionCount;
    private Integer fixedRightPosition;
    @Column(length = 32)
    private String schemaVersion;
    @Column(length = 64)
    private String contentSha256;
    @Column(length = Length.LONG32)
    private String approvedPayload;

    protected QuestionVersion() {}

    public QuestionVersion(String questionKey, String revision, LearningConcept concept,
                           String difficulty, String equivalentGroup, String prompt,
                           String expectedAnswer, String explanation) {
        this.questionKey = questionKey;
        this.revision = revision;
        this.concept = concept;
        this.difficulty = difficulty;
        this.equivalentGroup = equivalentGroup;
        this.prompt = prompt;
        this.expectedAnswer = expectedAnswer;
        this.explanation = explanation;
    }

    public Long getId() { return id; }
    public String getQuestionKey() { return questionKey; }
    public String getRevision() { return revision; }
    public LearningConcept getConcept() { return concept; }
    public String getDifficulty() { return difficulty; }
    public String getEquivalentGroup() { return equivalentGroup; }
    public String getPrompt() { return prompt; }
    @JsonIgnore public String getExpectedAnswer() { return expectedAnswer; }
    @JsonIgnore public String getExplanation() { return explanation; }
    @JsonIgnore public String getApprovedPayload() { return approvedPayload; }
    public Stage getStageId() { return stageId; }
    public QuestionType getQuestionType() { return questionType; }
    public Integer getOptionCount() { return optionCount; }
    Integer fixedRightPosition() { return fixedRightPosition; }
    public String getSchemaVersion() { return schemaVersion; }
    public String getContentSha256() { return contentSha256; }

    void pinApprovedContent(Stage stage, QuestionType type, int options, Integer rightPosition, String schema, String payload) {
        stageId = stage;
        questionType = type;
        optionCount = options;
        fixedRightPosition = rightPosition;
        schemaVersion = schema;
        contentSha256 = revision;
        approvedPayload = payload;
    }
}
