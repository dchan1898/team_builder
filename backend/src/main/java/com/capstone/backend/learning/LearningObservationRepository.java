package com.capstone.backend.learning;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LearningObservationRepository extends JpaRepository<LearningObservation,Long> {
    long countByAnswerId(long answerId);
    @Query("select max(o.stageOrder) from LearningObservation o where o.user.id=:userId "
        + "and o.attemptKey=:attemptKey and o.answer is null and o.questionId like 'fixture-observation-%'")
    Integer fixtureReachedStage(@Param("userId") long userId, @Param("attemptKey") String attemptKey);
    boolean existsByUserIdAndAttemptKeyAndQuestionId(Long userId,String attemptKey,String questionId);
}
