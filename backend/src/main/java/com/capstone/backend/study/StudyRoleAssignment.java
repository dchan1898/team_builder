package com.capstone.backend.study;

import com.capstone.backend.post.Post;
import com.capstone.backend.user.User;
import jakarta.persistence.*;

@Entity
@Table(name="study_role_assignments",
       uniqueConstraints=@UniqueConstraint(columnNames={"post_id","user_id"}))
public class StudyRoleAssignment {
    public enum Role { MENTOR, MENTEE }
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional=false) @JoinColumn(name="post_id") private Post post;
    @ManyToOne(optional=false) @JoinColumn(name="user_id") private User user;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private Role role;
    protected StudyRoleAssignment(){}
    public StudyRoleAssignment(Post post,User user,Role role){
        this.post=post;this.user=user;this.role=role;
    }
    public Long getUserId(){return user.getId();}
    public Role getRole(){return role;}
}
