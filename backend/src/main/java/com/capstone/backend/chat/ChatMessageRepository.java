package com.capstone.backend.chat;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
public interface ChatMessageRepository extends JpaRepository<ChatMessage,Long>{
 List<ChatMessage> findByRoomIdAndIdGreaterThanOrderByIdAsc(Long roomId,Long afterId,Pageable page);
 Optional<ChatMessage> findByRoomIdAndSenderIdAndClientMessageId(Long roomId,Long senderId,String key);
}
