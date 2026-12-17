-- Additive migration. Existing users stay unverified; no automatic trust/backfill.
ALTER TABLE users
    ADD COLUMN email_verified_at DATETIME(6) NULL,
    ADD COLUMN nickname VARCHAR(20) NULL,
    ADD COLUMN verified_school VARCHAR(30) NULL;
CREATE TABLE email_verifications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE,
    code_hash VARCHAR(255) NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    failed_attempts INT NOT NULL,
    used_at DATETIME(6) NULL,
    CONSTRAINT fk_email_verification_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB;
