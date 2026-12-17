package com.capstone.backend.post;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;
public record CreatePostRequest(
    @NotBlank @Size(max=200) String title, @NotNull @Size(max=10000) String contents,
    @Size(max=100) String topic, @Size(max=500) String goal,
    OffsetDateTime startAt, OffsetDateTime endAt, @Size(max=255) String location,
    @Min(2) @Max(4) Integer capacity,
    @Size(max=10) List<@NotBlank @Size(max=30) String> tags,
    StudyMode studyMode
) {
    public boolean hasStudyFields() {
        return topic!=null || goal!=null || startAt!=null || endAt!=null || location!=null || capacity!=null || tags!=null;
    }
    public void validateStudy() {
        if(topic==null||topic.isBlank()||goal==null||goal.isBlank()||location==null||location.isBlank()||capacity==null)
            throw new IllegalArgumentException("스터디 주제·목표·장소·정원을 입력해주세요. 장소는 추후 협의로 선택할 수 있습니다.");
        if((startAt==null)!=(endAt==null))
            throw new IllegalArgumentException("시작·종료 시각을 모두 입력하거나 일정을 추후 협의로 선택해주세요.");
        if(startAt!=null && (!startAt.isAfter(OffsetDateTime.now()) || !endAt.isAfter(startAt)))
            throw new IllegalArgumentException("미래의 시작 시각과 그 이후의 종료 시각을 입력해주세요.");
    }
}
