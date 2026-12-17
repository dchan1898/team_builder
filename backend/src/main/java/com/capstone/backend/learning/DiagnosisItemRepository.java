package com.capstone.backend.learning;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiagnosisItemRepository extends JpaRepository<DiagnosisItem, Long> {
    @org.springframework.data.jpa.repository.Query("""
        select count(i) > 0 from DiagnosisItem i where i.round.id = :id and not exists
            (select a.id from DiagnosisAnswer a where a.item = i and a.correct is not null)
        """)
    boolean hasUnfinishedItem(@org.springframework.data.repository.query.Param("id") long roundId);

    long countByRoundId(long roundId);
    Optional<DiagnosisItem> findByIdAndRoundId(long id, long roundId);
    @EntityGraph(attributePaths = "questionVersion")
    List<DiagnosisItem> findByRoundIdAndRoundUserIdOrderByPositionAsc(long roundId, long userId);
}
