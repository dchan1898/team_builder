package com.capstone.backend.learning;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiagnosisGradeAttemptRepository extends JpaRepository<DiagnosisGradeAttempt, Long> {
    Optional<DiagnosisGradeAttempt> findFirstByAnswerIdOrderByAttemptNumberDesc(long answerId);
}
