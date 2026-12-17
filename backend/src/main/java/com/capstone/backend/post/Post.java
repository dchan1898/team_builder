package com.capstone.backend.post;

import com.capstone.backend.user.User;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

@Entity
@Table(name = "posts")
public class Post {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 200)
    private String title;
    @Column(nullable = false, length = 10000)
    private String contents;
    @ManyToOne(optional = false)
    private User author;
    private LocalDate date;
    private String topic;
    @Column(length = 500) private String goal;
    private OffsetDateTime startAt;
    private OffsetDateTime endAt;
    private String location;
    private Integer capacity;
    @Enumerated(EnumType.STRING) private StudyMode studyMode = StudyMode.GENERAL;
    @ElementCollection private List<String> tags = new ArrayList<>();
    public void configureStudy(String topic, String goal, OffsetDateTime startAt, OffsetDateTime endAt,
            String location, Integer capacity, List<String> tags) {
        configureStudy(topic,goal,startAt,endAt,location,capacity,tags,StudyMode.GENERAL);
    }
    public void configureStudy(String topic, String goal, OffsetDateTime startAt, OffsetDateTime endAt,
            String location, Integer capacity, List<String> tags, StudyMode studyMode) {
        this.topic=topic; this.goal=goal; this.startAt=startAt; this.endAt=endAt;
        this.location=location; this.capacity=capacity; this.tags=new ArrayList<>(tags);
        this.studyMode=studyMode==null?StudyMode.GENERAL:studyMode;
    }
    public String getTopic() { return topic; }
    public String getGoal() { return goal; }
    public OffsetDateTime getStartAt() { return startAt; }
    public OffsetDateTime getEndAt() { return endAt; }
    public String getLocation() { return location; }
    public Integer getCapacity() { return capacity; }
    public StudyMode getStudyMode() { return studyMode==null?StudyMode.GENERAL:studyMode; }
    public List<String> getTags() { return tags; }
    public boolean isStudy() { return capacity != null; }
    public boolean hasStarted() { return startAt != null && !startAt.isAfter(OffsetDateTime.now()); }
    protected Post() {}
    public Post(String title, String contents, User author) {
        this.title = title; this.contents = contents; this.author = author; this.date = LocalDate.now();
    }
    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getContents() { return contents; }
    public User getAuthor() { return author; }
    public LocalDate getDate() { return date; }
}
