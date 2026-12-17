package com.capstone.backend.chat;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
public interface ChatRoomRepository extends JpaRepository<ChatRoom,Long>{
 Optional<ChatRoom> findByPostIdAndRequesterId(Long postId,Long requesterId);
 @Query("select r from ChatRoom r where r.requester.id=:id or r.post.author.id=:id order by r.updatedAt desc,r.id desc")
 List<ChatRoom> forUser(@Param("id")Long userId);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select r from ChatRoom r where r.id=:id")
 Optional<ChatRoom> lockById(@Param("id")Long id);
}
