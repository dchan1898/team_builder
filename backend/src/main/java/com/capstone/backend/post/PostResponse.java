package com.capstone.backend.post;
import java.time.*;
import java.util.List;
public record PostResponse(Long id, String title, String contents, String author, LocalDate date,
    Long authorId, String topic, List<String> tags, String goal, OffsetDateTime startAt,
    OffsetDateTime endAt, String location, Integer capacity, Integer confirmedCount,
    String recruitmentStatus, boolean canManage, String myApplicationStatus,
    StudyMode studyMode, java.util.Map<Long,String> roles,
    java.util.Set<Long> mentorCandidateUserIds) {}
