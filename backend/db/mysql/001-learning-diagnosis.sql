-- Run against capstone_study_db. This migration creates learning tables only.
CREATE TABLE IF NOT EXISTS learning_concepts (
    concept_code VARCHAR(80) NOT NULL,
    name VARCHAR(200) NOT NULL,
    PRIMARY KEY (concept_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_question_versions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    question_key VARCHAR(80) NOT NULL,
    revision VARCHAR(64) NOT NULL,
    concept_code VARCHAR(80) NOT NULL,
    difficulty VARCHAR(64) NOT NULL,
    equivalent_group VARCHAR(80),
    prompt LONGTEXT NOT NULL,
    expected_answer LONGTEXT NOT NULL,
    explanation LONGTEXT,
    PRIMARY KEY (id),
    CONSTRAINT uk_learning_question_revision UNIQUE (question_key, revision),
    CONSTRAINT uk_learning_question_version_key UNIQUE (id, question_key),
    KEY ix_learning_question_concept (concept_code),
    CONSTRAINT fk_learning_question_concept FOREIGN KEY (concept_code) REFERENCES learning_concepts (concept_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_question_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT,
    question_version_id BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    decision ENUM('APPROVED', 'REJECTED', 'REVOKED') NOT NULL,
    reviewed_at DATETIME(6) NOT NULL,
    note VARCHAR(1000),
    PRIMARY KEY (id),
    KEY ix_learning_review_version_id (question_version_id, id),
    CONSTRAINT fk_learning_review_version FOREIGN KEY (question_version_id) REFERENCES learning_question_versions (id),
    CONSTRAINT fk_learning_review_reviewer FOREIGN KEY (reviewer_id) REFERENCES users (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_diagnosis_rounds (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    pre_round_id BIGINT,
    round_type ENUM('PRE', 'POST') NOT NULL,
    round_status ENUM('IN_PROGRESS', 'COMPLETED') NOT NULL,
    parameter_version VARCHAR(64) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    completed_at DATETIME(6),
    row_version BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_learning_round_owner UNIQUE (id, user_id),
    KEY ix_learning_round_user_history (user_id, id),
    CONSTRAINT fk_learning_round_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_learning_round_same_owner FOREIGN KEY (pre_round_id, user_id)
        REFERENCES learning_diagnosis_rounds (id, user_id),
    CONSTRAINT ck_learning_round_type CHECK (
        (round_type = 'PRE' AND pre_round_id IS NULL) OR (round_type = 'POST' AND pre_round_id IS NOT NULL)),
    CONSTRAINT ck_learning_round_completion CHECK (
        (round_status = 'IN_PROGRESS' AND completed_at IS NULL) OR
        (round_status = 'COMPLETED' AND completed_at IS NOT NULL))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_diagnosis_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    round_id BIGINT NOT NULL,
    question_version_id BIGINT NOT NULL,
    question_key VARCHAR(80) NOT NULL,
    item_position INT NOT NULL,
    selection_reason VARCHAR(128),
    PRIMARY KEY (id),
    CONSTRAINT uk_learning_item_question UNIQUE (round_id, question_key),
    CONSTRAINT uk_learning_item_position UNIQUE (round_id, item_position),
    CONSTRAINT uk_learning_item_round UNIQUE (id, round_id),
    CONSTRAINT fk_learning_item_diagnosis FOREIGN KEY (round_id) REFERENCES learning_diagnosis_rounds (id),
    CONSTRAINT fk_learning_item_question_version FOREIGN KEY (question_version_id, question_key)
        REFERENCES learning_question_versions (id, question_key),
    CONSTRAINT ck_learning_item_position CHECK (item_position > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_diagnosis_answers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    item_id BIGINT NOT NULL,
    round_id BIGINT NOT NULL,
    response_order INT NOT NULL,
    submitted_answer LONGTEXT NOT NULL,
    correct BIT NOT NULL,
    answered_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_learning_answer_item UNIQUE (item_id),
    CONSTRAINT uk_learning_answer_sequence UNIQUE (round_id, response_order),
    CONSTRAINT fk_learning_answer_item_round FOREIGN KEY (item_id, round_id)
        REFERENCES learning_diagnosis_items (id, round_id),
    CONSTRAINT ck_learning_response_order CHECK (response_order > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_diagnosis_results (
    id BIGINT NOT NULL AUTO_INCREMENT,
    round_id BIGINT NOT NULL,
    concept_code VARCHAR(80) NOT NULL,
    estimate DECIMAL(17,16),
    evidence_count INT NOT NULL,
    deferred BIT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_learning_result_concept UNIQUE (round_id, concept_code),
    CONSTRAINT fk_learning_result_round FOREIGN KEY (round_id) REFERENCES learning_diagnosis_rounds (id),
    CONSTRAINT fk_learning_result_concept FOREIGN KEY (concept_code) REFERENCES learning_concepts (concept_code),
    CONSTRAINT ck_learning_result_evidence CHECK (
        evidence_count >= 0 AND ((estimate IS NULL AND deferred = TRUE) OR
        (estimate IS NOT NULL AND estimate >= 0 AND estimate <= 1)))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS learning_diagnosis_result_reasons (
    result_id BIGINT NOT NULL,
    reason_code VARCHAR(80) NOT NULL,
    CONSTRAINT uk_learning_result_reason UNIQUE (result_id, reason_code),
    CONSTRAINT fk_learning_reason_result FOREIGN KEY (result_id) REFERENCES learning_diagnosis_results (id)
) ENGINE=InnoDB;
