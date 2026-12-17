package com.capstone.backend.learning;

import jakarta.persistence.*;

@Entity
@Table(name = "learning_concepts")
public class LearningConcept {
    @Id
    @Column(name = "concept_code", length = 80)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    protected LearningConcept() {}

    public LearningConcept(String code, String name) {
        this.code = code;
        this.name = name;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
}
