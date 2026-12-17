package com.capstone.backend.learning;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiagnosisStageResultRepository extends JpaRepository<DiagnosisStageResult, Long> {
    List<DiagnosisStageResult> findByRoundIdAndRoundUserId(long roundId, long userId);
}
