package com.capstone.backend.learning;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiagnosisConceptResultRepository extends JpaRepository<DiagnosisConceptResult, Long> {
    @EntityGraph(attributePaths = {"concept", "reasonCodes"})
    List<DiagnosisConceptResult> findByRoundIdAndRoundUserIdOrderByConceptCodeAsc(long roundId, long userId);
}
