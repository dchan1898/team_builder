package com.capstone.backend.chat;
import jakarta.persistence.*;
import com.capstone.backend.user.User;
import java.time.OffsetDateTime;
@Entity
@Table(name="chat_messages",uniqueConstraints=@UniqueConstraint(columnNames={"room_id","sender_id","client_message_id"}),indexes=@Index(columnList="room_id,id"))
public class ChatMessage {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(optional=false) @JoinColumn(name="room_id") private ChatRoom room;
 @ManyToOne(optional=false) @JoinColumn(name="sender_id") private User sender;
 @Column(nullable=false,length=2000) private String content;
 @Column(name="client_message_id",nullable=false,length=64) private String clientMessageId;
 private OffsetDateTime createdAt;
 protected ChatMessage(){}
 public ChatMessage(ChatRoom room,User sender,String content,String key){this.room=room;this.sender=sender;this.content=content;this.clientMessageId=key;this.createdAt=OffsetDateTime.now();}
 public Long getId(){return id;} public User getSender(){return sender;} public String getContent(){return content;} public String getClientMessageId(){return clientMessageId;} public OffsetDateTime getCreatedAt(){return createdAt;}
}
