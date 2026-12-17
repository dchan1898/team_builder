-- Apply after 001 and the baseline main tables. MySQL DDL commits implicitly.
ALTER TABLE learning_diagnosis_rounds
    ADD assessment_mode ENUM('LEVEL','PROMOTION'),
    ADD stage_id ENUM('ADVANCED','BASIC','BEGINNER','INTERMEDIATE'),
    ADD run_number INT,
    ADD policy_version VARCHAR(64),
    ADD initial_posterior DOUBLE,
    ADD initial_prior DOUBLE,
    ADD initial_answer_count INT,
    ADD CONSTRAINT uk_learning_round_run UNIQUE (user_id,round_type,assessment_mode,stage_id,run_number),
    ADD CONSTRAINT ck_learning_assessment_metadata CHECK (
        (assessment_mode IS NULL AND stage_id IS NULL AND run_number IS NULL AND policy_version IS NULL
            AND initial_posterior IS NULL AND initial_prior IS NULL AND initial_answer_count IS NULL)
        OR (assessment_mode IS NOT NULL AND stage_id IS NOT NULL AND run_number IS NOT NULL AND run_number > 0
            AND policy_version IS NOT NULL AND initial_posterior IS NOT NULL AND initial_posterior BETWEEN 0 AND 1
            AND initial_prior IS NOT NULL AND initial_prior BETWEEN 0 AND 1
            AND initial_answer_count IS NOT NULL AND initial_answer_count >= 0
            AND (round_type = 'PRE' OR assessment_mode = 'LEVEL')));

ALTER TABLE learning_question_versions
    ADD stage_id ENUM('ADVANCED','BASIC','BEGINNER','INTERMEDIATE'),
    ADD question_type ENUM('MULTIPLE_CHOICE','SHORT_ANSWER'),
    ADD option_count INT,
    ADD fixed_right_position INT,
    ADD schema_version VARCHAR(32),
    ADD content_sha256 VARCHAR(64),
    ADD approved_payload LONGTEXT,
    ADD KEY ix_learning_question_stage (stage_id,concept_code,difficulty);

ALTER TABLE learning_diagnosis_items ADD right_position INT;

ALTER TABLE learning_diagnosis_answers
    MODIFY correct BIT NULL,
    ADD submission_key VARBINARY(128),
    ADD CONSTRAINT uk_learning_answer_submission UNIQUE (round_id,submission_key);

CREATE TABLE learning_diagnosis_grade_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    answer_id BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    verdict ENUM('CORRECT','INCORRECT','NEEDS_REVIEW','RUNNING') NOT NULL,
    rule_version VARCHAR(64) NOT NULL,
    model_version VARCHAR(100),
    reason_code VARCHAR(80),
    started_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6),
    CONSTRAINT uk_learning_grade_attempt UNIQUE (answer_id,attempt_number),
    CONSTRAINT fk_learning_grade_answer FOREIGN KEY (answer_id) REFERENCES learning_diagnosis_answers (id),
    CONSTRAINT ck_learning_grade_attempt CHECK (attempt_number BETWEEN 1 AND 3),
    CONSTRAINT ck_learning_grade_finished CHECK (
        (verdict = 'RUNNING' AND finished_at IS NULL) OR (verdict <> 'RUNNING' AND finished_at IS NOT NULL))
) ENGINE=InnoDB;

CREATE TABLE learning_diagnosis_stage_results (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    round_id BIGINT NOT NULL,
    stage_id ENUM('ADVANCED','BASIC','BEGINNER','INTERMEDIATE') NOT NULL,
    observed_posterior DOUBLE,
    next_question_prior DOUBLE,
    evidence_count INT NOT NULL,
    status ENUM('AVAILABLE','DEFERRED') NOT NULL,
    reason_code VARCHAR(80),
    CONSTRAINT uk_learning_stage_result UNIQUE (round_id,stage_id),
    CONSTRAINT fk_learning_stage_round FOREIGN KEY (round_id) REFERENCES learning_diagnosis_rounds (id),
    CONSTRAINT ck_learning_stage_result CHECK (
        evidence_count >= 0 AND ((status = 'DEFERRED' AND observed_posterior IS NULL AND next_question_prior IS NULL)
        OR (status = 'AVAILABLE' AND observed_posterior IS NOT NULL AND observed_posterior BETWEEN 0 AND 1
            AND next_question_prior IS NOT NULL AND next_question_prior BETWEEN 0 AND 1)))
) ENGINE=InnoDB;

ALTER TABLE learning_observations
    ADD answer_id BIGINT,
    ADD CONSTRAINT uk_learning_observation_answer UNIQUE (answer_id),
    ADD CONSTRAINT fk_learning_observation_answer FOREIGN KEY (answer_id) REFERENCES learning_diagnosis_answers (id);
