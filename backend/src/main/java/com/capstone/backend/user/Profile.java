package com.capstone.backend.user;

import jakarta.persistence.*;

@Entity
public class Profile {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String university;
    private String desiredRole;
    private String availability;
    private String profileVisibility;
    private String name;
    private String major;
    private String techStack;

    @Column(length = 1000)
    private String introduction;

    @OneToOne
    private User user;

    protected Profile() {}

    public Profile(User user) {
        this.user = user;
        this.university = "";
        this.desiredRole = "";
        this.availability = "";
        this.profileVisibility = "";
        this.name = "";
        this.major = "";
        this.techStack = "";
        this.introduction = "";
    }

    public void update(String name, String university, String major, String desiredRole,
            String techStack, String introduction, String availability, String profileVisibility) {
        this.university = university;
        this.desiredRole = desiredRole;
        this.availability = availability;
        this.profileVisibility = profileVisibility;
        this.name = name;
        this.major = major;
        this.techStack = techStack;
        this.introduction = introduction;
    }

    public String getUniversity() { return university; }
    public String getDesiredRole() { return desiredRole; }
    public String getAvailability() { return availability; }
    public String getProfileVisibility() { return profileVisibility; }
    public String getName() { return name; }
    public String getMajor() { return major; }
    public String getTechStack() { return techStack; }
    public String getIntroduction() { return introduction; }
}
