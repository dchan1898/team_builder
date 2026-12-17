package com.capstone.backend.recommendation;

import com.capstone.ai.assessment.Stage;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

public record RecommendationResponse(Section level, Section mentor, Section topic,
                                     String algorithmVersion, OffsetDateTime calculatedAt,
                                     Stage basisStage, List<Stage> unlockedStages) {
    public record Item(Long postId,String title,String reason,List<String> reasonCodes,
                       Set<Long> mentorCandidateUserIds) {}
    public record Section(String status,List<String> reasonCodes,List<Item> items) {}
}
