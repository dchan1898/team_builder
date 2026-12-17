package com.capstone.backend.learning;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LearningConceptRepository extends JpaRepository<LearningConcept, String> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from LearningConcept c where c.code = :code")
    java.util.Optional<LearningConcept> lockConcept(@org.springframework.data.repository.query.Param("code") String code);
}
