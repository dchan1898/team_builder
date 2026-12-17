package com.capstone.backend.learning;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiagnosisAnswerRepository extends JpaRepository<DiagnosisAnswer, Long> {
    Optional<DiagnosisAnswer> findByItemRoundIdAndSubmissionKey(long roundId, byte[] key);
    Optional<DiagnosisAnswer> findByIdAndItemRoundId(long id, long roundId);
    @EntityGraph(attributePaths = {"item", "item.questionVersion"})
    List<DiagnosisAnswer> findByItemRoundIdAndItemRoundUserIdOrderByResponseOrderAsc(long roundId, long userId);
}
