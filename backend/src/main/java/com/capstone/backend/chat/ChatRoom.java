package com.capstone.backend.chat;
import jakarta.persistence.*;
import com.capstone.backend.post.Post;
import com.capstone.backend.user.User;
import java.time.OffsetDateTime;
@Entity
@Table(name="chat_rooms",uniqueConstraints=@UniqueConstraint(columnNames={"post_id","requester_id"}))
public class ChatRoom {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(optional=false) @JoinColumn(name="post_id") private Post post;
 @ManyToOne(optional=false) @JoinColumn(name="requester_id") private User requester;
 private OffsetDateTime updatedAt;
 protected ChatRoom(){}
 public ChatRoom(Post post,User requester){this.post=post;this.requester=requester;touch();}
 public void touch(){updatedAt=OffsetDateTime.now();}
 public Long getId(){return id;} public Post getPost(){return post;} public User getRequester(){return requester;} public OffsetDateTime getUpdatedAt(){return updatedAt;}
}
