package com.capstone.backend.study;
import jakarta.persistence.*;
import com.capstone.backend.post.Post;
import com.capstone.backend.user.User;
import java.time.OffsetDateTime;
@Entity
@Table(name="study_applications", uniqueConstraints=@UniqueConstraint(columnNames={"post_id","applicant_id"}))
public class Application {
    public enum Status { PENDING, ACCEPTED, REJECTED, CANCELLED }
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional=false) @JoinColumn(name="post_id") private Post post;
    @ManyToOne(optional=false) @JoinColumn(name="applicant_id") private User applicant;
    @Enumerated(EnumType.STRING) private Status status;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    protected Application() {}
    public Application(Post post, User applicant) {
        this.post=post;this.applicant=applicant;this.status=Status.PENDING;
        this.createdAt=OffsetDateTime.now();this.updatedAt=this.createdAt;
    }
    public void change(Status status) { this.status=status;this.updatedAt=OffsetDateTime.now(); }
    public Long getId(){return id;}
    public Post getPost(){return post;}
    public User getApplicant(){return applicant;}
    public Status getStatus(){return status;}
    public OffsetDateTime getCreatedAt(){return createdAt;}
    public OffsetDateTime getUpdatedAt(){return updatedAt;}
}
