package com.capstone.backend.chat;
import com.capstone.backend.common.SessionUsers;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController @RequestMapping("/api")
public class ChatController {
 private final ChatService chats;private final SessionUsers sessions;
 public ChatController(ChatService chats,SessionUsers sessions){this.chats=chats;this.sessions=sessions;}
 @PostMapping("/posts/{postId}/chat-room") public ChatService.RoomResponse open(@PathVariable Long postId,HttpSession s){return chats.open(postId,sessions.require(s));}
 @GetMapping("/chat-rooms") public List<ChatService.RoomResponse> list(HttpSession s){return chats.list(sessions.require(s));}
 @GetMapping("/chat-rooms/{id}") public ChatService.RoomResponse detail(@PathVariable Long id,HttpSession s){return chats.detail(id,sessions.require(s));}
 @GetMapping("/chat-rooms/{id}/messages") public ChatService.MessagePage history(@PathVariable Long id,@RequestParam(defaultValue="0")long afterId,HttpSession s){return chats.history(id,afterId,sessions.require(s));}
 public record SendRequest(@NotBlank @Size(max=2000)String content,@NotBlank @Size(max=64) @Pattern(regexp="[A-Za-z0-9-]+") String clientMessageId){}
 @PostMapping("/chat-rooms/{id}/messages") public ChatService.MessageResponse send(@PathVariable Long id,@Valid @RequestBody SendRequest r,HttpSession s){return chats.send(id,r.content(),r.clientMessageId(),sessions.require(s));}
}
