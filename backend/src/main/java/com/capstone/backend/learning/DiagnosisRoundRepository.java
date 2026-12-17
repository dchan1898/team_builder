package com.capstone.backend.learning;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DiagnosisRoundRepository extends JpaRepository<DiagnosisRound, Long> {
    @Query("""
        select coalesce(max(r.runNumber), 0) from DiagnosisRound r
        where r.user.id = :userId and r.type = :type and r.assessmentMode = :mode and r.stageId = :stage
        """)
    int lastRun(@Param("userId") long userId, @Param("type") DiagnosisRound.Type type,
                @Param("mode") com.capstone.ai.assessment.AssessmentEngine.Mode mode,
                @Param("stage") com.capstone.ai.assessment.Stage stage);
    Optional<DiagnosisRound> findByIdAndUserId(long id, long userId);

    List<DiagnosisRound> findByUserIdOrderByIdDesc(long userId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select diagnosis from DiagnosisRound diagnosis where diagnosis.id = :id and diagnosis.user.id = :userId")
    Optional<DiagnosisRound> lockOwnedRound(@Param("id") long id, @Param("userId") long userId);
}
