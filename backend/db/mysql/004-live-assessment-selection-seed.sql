-- Run after the existing baseline and migrations 001/002.
-- Nullable preserves historical rounds without inventing a past question plan.
-- New live rounds persist their random selection seed in the application.
-- Apply once manually, or use local_mysql.py migrate for checked repeat runs.
ALTER TABLE learning_diagnosis_rounds
    ADD COLUMN selection_seed BIGINT NULL;
