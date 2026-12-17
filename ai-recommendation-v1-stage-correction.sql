-- Correction of the synthetic recommendation test stages only.
-- Open this entire file in a NEW Workbench tab and execute all statements.
-- Expected result: CORRECTED, 9 states, 94 observations; or ALREADY_CORRECT.
-- Does not change real assessments, P(L), counts, posts, or membership.
USE capstone_recommendation_test;
SET NAMES utf8mb4;
DROP TEMPORARY TABLE IF EXISTS rec_fixture_stage_map;
CREATE TEMPORARY TABLE rec_fixture_stage_map(
  email VARCHAR(255) PRIMARY KEY, attempt VARCHAR(255) NOT NULL,
  old_stage INT NOT NULL, new_stage INT NOT NULL, pl DOUBLE NOT NULL, changes INT NOT NULL
) ENGINE=InnoDB;
INSERT INTO rec_fixture_stage_map VALUES
('fixture-rec-v1-g02-m01@example.invalid','fixture-recommendation-v1:g02-m01',1,2,0.42,6),
('fixture-rec-v1-g02-m02@example.invalid','fixture-recommendation-v1:g02-m02',1,2,0.5,8),
('fixture-rec-v1-g03-m01@example.invalid','fixture-recommendation-v1:g03-m01',1,3,0.85,12),
('fixture-rec-v1-g03-m02@example.invalid','fixture-recommendation-v1:g03-m02',1,3,0.45,7),
('fixture-rec-v1-g03-m03@example.invalid','fixture-recommendation-v1:g03-m03',1,3,0.35,5),
('fixture-rec-v1-g04-m01@example.invalid','fixture-recommendation-v1:g04-m01',2,3,0.55,10),
('fixture-rec-v1-g04-m02@example.invalid','fixture-recommendation-v1:g04-m02',2,3,0.65,12),
('fixture-rec-v1-g07-m01@example.invalid','fixture-recommendation-v1:g07-m01',3,4,0.9,20),
('fixture-rec-v1-g07-m02@example.invalid','fixture-recommendation-v1:g07-m02',3,4,0.55,14);
SET @rec_safe=0, @rec_already=0, @rec_states=0, @rec_observations=0;
START TRANSACTION;
SELECT u.id FROM users u JOIN rec_fixture_stage_map m ON u.email=m.email ORDER BY u.id FOR UPDATE;
SELECT COUNT(*) INTO @rec_safe
FROM rec_fixture_stage_map m JOIN users u ON u.email=m.email
JOIN user_stage_states s ON s.user_id=u.id
WHERE DATABASE()='capstone_recommendation_test'
  AND (SELECT COUNT(*) FROM user_stage_states ss WHERE ss.user_id=u.id)=1
  AND s.stage_order=m.old_stage AND s.parameter_version='fixture-recommendation-v1'
  AND ABS(s.observed_posterior-m.pl)<0.000000001 AND ABS(s.next_question_prior-m.pl)<0.000000001
  AND s.change_count=m.changes AND s.answer_count=m.changes
  AND (SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id)=m.changes
  AND (SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id AND o.stage_order=m.old_stage
      AND o.attempt_key=m.attempt AND o.question_id LIKE 'fixture-observation-%' AND o.answer_id IS NULL AND o.changed=b'1')=m.changes
  AND NOT EXISTS(SELECT 1 FROM learning_diagnosis_rounds r WHERE r.user_id=u.id);
SELECT COUNT(*) INTO @rec_already
FROM rec_fixture_stage_map m JOIN users u ON u.email=m.email
JOIN user_stage_states s ON s.user_id=u.id
WHERE DATABASE()='capstone_recommendation_test'
  AND (SELECT COUNT(*) FROM user_stage_states ss WHERE ss.user_id=u.id)=1
  AND s.stage_order=m.new_stage AND s.parameter_version='fixture-recommendation-v1'
  AND ABS(s.observed_posterior-m.pl)<0.000000001 AND ABS(s.next_question_prior-m.pl)<0.000000001
  AND s.change_count=m.changes AND s.answer_count=m.changes
  AND (SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id)=m.changes
  AND (SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id AND o.stage_order=m.new_stage
      AND o.attempt_key=m.attempt AND o.question_id LIKE 'fixture-observation-%' AND o.answer_id IS NULL AND o.changed=b'1')=m.changes
  AND NOT EXISTS(SELECT 1 FROM learning_diagnosis_rounds r WHERE r.user_id=u.id);
-- All nine rows must pass the preflight; update both related tables in one atomic statement.
UPDATE user_stage_states s
JOIN users u ON u.id=s.user_id
JOIN rec_fixture_stage_map m ON u.email=m.email
JOIN learning_observations o ON o.user_id=u.id AND o.attempt_key=m.attempt AND o.stage_order=m.old_stage AND o.answer_id IS NULL
SET s.stage_order=m.new_stage, o.stage_order=m.new_stage
WHERE @rec_safe=9 AND s.stage_order=m.old_stage AND s.parameter_version='fixture-recommendation-v1';
SET @rec_affected=ROW_COUNT();
SELECT COUNT(*) INTO @rec_states FROM rec_fixture_stage_map m JOIN users u ON u.email=m.email
JOIN user_stage_states s ON s.user_id=u.id AND s.stage_order=m.new_stage AND s.parameter_version='fixture-recommendation-v1';
SELECT COUNT(*) INTO @rec_observations FROM rec_fixture_stage_map m JOIN users u ON u.email=m.email
JOIN learning_observations o ON o.user_id=u.id AND o.attempt_key=m.attempt AND o.stage_order=m.new_stage AND o.answer_id IS NULL;
COMMIT;
SELECT CASE WHEN @rec_safe=9 AND @rec_affected=103 AND @rec_states=9 AND @rec_observations=94 THEN 'CORRECTED'
            WHEN @rec_already=9 AND @rec_states=9 AND @rec_observations=94 THEN 'ALREADY_CORRECT'
            ELSE 'CHECK_REQUIRED' END AS correction_result,
       @rec_states AS corrected_states,@rec_observations AS corrected_observations;
DROP TEMPORARY TABLE IF EXISTS rec_fixture_stage_map;
