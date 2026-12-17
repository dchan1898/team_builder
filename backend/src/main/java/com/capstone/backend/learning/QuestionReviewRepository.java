package com.capstone.backend.learning;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestionReviewRepository extends JpaRepository<QuestionReview, Long> {
    List<QuestionReview> findByQuestionVersionIdOrderByIdAsc(long questionVersionId);
}
