-- Add earlier-stage synthetic P(L) for the existing local recommendation fixture.
-- No assessment rounds, answers, or observations are created. Original final-stage states stay intact.
USE capstone_recommendation_test;
SET NAMES utf8mb4;
CREATE TEMPORARY TABLE rec_fixture_prior_pl_v1(
    email VARCHAR(255) NOT NULL, final_stage INT NOT NULL, final_pl DOUBLE NOT NULL,
    final_changes BIGINT NOT NULL, prior_stage INT NOT NULL, prior_pl DOUBLE NOT NULL,
    PRIMARY KEY(email,prior_stage)
) ENGINE=InnoDB;
INSERT INTO rec_fixture_prior_pl_v1 VALUES
('fixture-rec-v1-g02-m01@example.invalid',2,0.42,6,1,0.54),
('fixture-rec-v1-g02-m02@example.invalid',2,0.5,8,1,0.6),
('fixture-rec-v1-g03-m01@example.invalid',3,0.85,12,1,0.91),
('fixture-rec-v1-g03-m01@example.invalid',3,0.85,12,2,0.88),
('fixture-rec-v1-g03-m02@example.invalid',3,0.45,7,1,0.67),
('fixture-rec-v1-g03-m02@example.invalid',3,0.45,7,2,0.56),
('fixture-rec-v1-g03-m03@example.invalid',3,0.35,5,1,0.61),
('fixture-rec-v1-g03-m03@example.invalid',3,0.35,5,2,0.48),
('fixture-rec-v1-g04-m01@example.invalid',3,0.55,10,1,0.73),
('fixture-rec-v1-g04-m01@example.invalid',3,0.55,10,2,0.64),
('fixture-rec-v1-g04-m02@example.invalid',3,0.65,12,1,0.79),
('fixture-rec-v1-g04-m02@example.invalid',3,0.65,12,2,0.72),
('fixture-rec-v1-g05-m01@example.invalid',2,0.75,14,1,0.8),
('fixture-rec-v1-g05-m02@example.invalid',2,0.75,14,1,0.8),
('fixture-rec-v1-g05-m03@example.invalid',2,0.4,6,1,0.52),
('fixture-rec-v1-g06-m01@example.invalid',3,0.5,15,1,0.7),
('fixture-rec-v1-g06-m01@example.invalid',3,0.5,15,2,0.6),
('fixture-rec-v1-g06-m02@example.invalid',3,0.6,16,1,0.76),
('fixture-rec-v1-g06-m02@example.invalid',3,0.6,16,2,0.68),
('fixture-rec-v1-g06-m03@example.invalid',3,0.7,18,1,0.82),
('fixture-rec-v1-g06-m03@example.invalid',3,0.7,18,2,0.76),
('fixture-rec-v1-g07-m01@example.invalid',4,0.9,20,1,0.96),
('fixture-rec-v1-g07-m01@example.invalid',4,0.9,20,2,0.94),
('fixture-rec-v1-g07-m01@example.invalid',4,0.9,20,3,0.92),
('fixture-rec-v1-g07-m02@example.invalid',4,0.55,14,1,0.82),
('fixture-rec-v1-g07-m02@example.invalid',4,0.55,14,2,0.73),
('fixture-rec-v1-g07-m02@example.invalid',4,0.55,14,3,0.64),
('fixture-rec-v1-g08-m01@example.invalid',4,0.65,22,1,0.86),
('fixture-rec-v1-g08-m01@example.invalid',4,0.65,22,2,0.79),
('fixture-rec-v1-g08-m01@example.invalid',4,0.65,22,3,0.72),
('fixture-rec-v1-g08-m02@example.invalid',4,0.7,24,1,0.88),
('fixture-rec-v1-g08-m02@example.invalid',4,0.7,24,2,0.82),
('fixture-rec-v1-g08-m02@example.invalid',4,0.7,24,3,0.76),
('fixture-rec-v1-g08-m03@example.invalid',4,0.8,25,1,0.92),
('fixture-rec-v1-g08-m03@example.invalid',4,0.8,25,2,0.88),
('fixture-rec-v1-g08-m03@example.invalid',4,0.8,25,3,0.84),
('fixture-rec-v1-g08-m04@example.invalid',4,0.85,26,1,0.94),
('fixture-rec-v1-g08-m04@example.invalid',4,0.85,26,2,0.91),
('fixture-rec-v1-g08-m04@example.invalid',4,0.85,26,3,0.88),
('fixture-rec-v1-g09-m03@example.invalid',2,0.7,10,1,0.76),
('fixture-rec-v1-g10-m01@example.invalid',2,0.55,12,1,0.64),
('fixture-rec-v1-g10-m02@example.invalid',3,0.8,18,1,0.88),
('fixture-rec-v1-g10-m02@example.invalid',3,0.8,18,2,0.84),
('fixture-rec-v1-viewer-beginner@example.invalid',2,0.6,12,1,0.68),
('fixture-rec-v1-viewer-intermediate@example.invalid',3,0.65,18,1,0.79),
('fixture-rec-v1-viewer-intermediate@example.invalid',3,0.65,18,2,0.72),
('fixture-rec-v1-viewer-advanced@example.invalid',4,0.75,24,1,0.9),
('fixture-rec-v1-viewer-advanced@example.invalid',4,0.75,24,2,0.85),
('fixture-rec-v1-viewer-advanced@example.invalid',4,0.75,24,3,0.8);
SET @rec_pl_safe=0, @rec_pl_inserted=0, @rec_pl_verified=0;
START TRANSACTION;
SELECT u.id FROM users u JOIN (SELECT DISTINCT email FROM rec_fixture_prior_pl_v1) p ON u.email=p.email
ORDER BY u.id FOR UPDATE;
SELECT COUNT(*) INTO @rec_pl_safe
FROM rec_fixture_prior_pl_v1 p JOIN users u ON u.email=p.email
JOIN user_stage_states f ON f.user_id=u.id AND f.stage_order=p.final_stage
LEFT JOIN user_stage_states existing ON existing.user_id=u.id AND existing.stage_order=p.prior_stage
WHERE f.parameter_version='fixture-recommendation-v1'
AND ABS(f.observed_posterior-p.final_pl)<0.000000001 AND ABS(f.next_question_prior-p.final_pl)<0.000000001
AND f.change_count=p.final_changes AND f.answer_count=p.final_changes
AND NOT EXISTS(SELECT 1 FROM learning_diagnosis_rounds r WHERE r.user_id=u.id)
AND NOT EXISTS(SELECT 1 FROM user_stage_states other WHERE other.user_id=u.id AND other.stage_order>p.final_stage)
AND (SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id)=p.final_changes
AND (SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id
AND o.stage_order=p.final_stage AND o.attempt_key=CONCAT('fixture-recommendation-v1:',SUBSTRING_INDEX(SUBSTRING(u.email,16),'@',1))
AND o.answer_id IS NULL)=p.final_changes
AND (existing.id IS NULL OR (existing.parameter_version='fixture-recommendation-v1'
AND ABS(existing.observed_posterior-p.prior_pl)<0.000000001 AND ABS(existing.next_question_prior-p.prior_pl)<0.000000001
AND existing.answer_count=0 AND existing.change_count=0));
INSERT INTO user_stage_states (user_id,stage_order,observed_posterior,next_question_prior,change_count,answer_count,parameter_version)
SELECT u.id,p.prior_stage,p.prior_pl,p.prior_pl,0,0,'fixture-recommendation-v1'
FROM rec_fixture_prior_pl_v1 p JOIN users u ON u.email=p.email
LEFT JOIN user_stage_states s ON s.user_id=u.id AND s.stage_order=p.prior_stage
WHERE @rec_pl_safe=49 AND s.id IS NULL;
SET @rec_pl_inserted=ROW_COUNT();
SELECT COUNT(*) INTO @rec_pl_verified FROM rec_fixture_prior_pl_v1 p JOIN users u ON u.email=p.email
JOIN user_stage_states s ON s.user_id=u.id AND s.stage_order=p.prior_stage
WHERE s.parameter_version='fixture-recommendation-v1' AND ABS(s.observed_posterior-p.prior_pl)<0.000000001
AND ABS(s.next_question_prior-p.prior_pl)<0.000000001 AND s.change_count=0 AND s.answer_count=0;
COMMIT;
SELECT CASE WHEN @rec_pl_safe=49 AND @rec_pl_verified=49 AND @rec_pl_inserted>0 THEN 'ADDED'
WHEN @rec_pl_safe=49 AND @rec_pl_verified=49 THEN 'ALREADY_CORRECT'
ELSE 'CHECK_REQUIRED' END AS result,@rec_pl_inserted AS added_rows,@rec_pl_verified AS verified_rows;
DROP TEMPORARY TABLE rec_fixture_prior_pl_v1;
