package com.capstone.backend.chat;
import com.capstone.backend.post.*;
import com.capstone.backend.user.*;
import com.capstone.backend.study.ApplicationRepository;
import com.capstone.backend.study.Application;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.PageRequest;
@Service @Transactional(readOnly=true)
public class ChatService {
 private final ChatRoomRepository rooms;private final ChatMessageRepository messages;private final PostRepository posts;private final UserRepository users;private final ApplicationRepository applications;
 public ChatService(ChatRoomRepository rooms,ChatMessageRepository messages,PostRepository posts,UserRepository users,ApplicationRepository applications){this.rooms=rooms;this.messages=messages;this.posts=posts;this.users=users;this.applications=applications;}
 private ResponseStatusException error(int status,String reason){return new ResponseStatusException(HttpStatus.valueOf(status),reason);}
 private void member(ChatRoom r,User u){if(!r.getRequester().getId().equals(u.getId())&&!r.getPost().getAuthor().getId().equals(u.getId()))throw error(403,"대화 당사자만 접근할 수 있습니다.");}
 private boolean canSend(ChatRoom r){return r.getPost().isStudy()&&!r.getPost().hasStarted();}
 public record RoomResponse(Long id,Long postId,String postTitle,String counterpart,boolean canSend,OffsetDateTime updatedAt){}
 public record MessageResponse(Long id,String content,boolean mine,String clientMessageId,OffsetDateTime createdAt){}
 public record MessagePage(List<MessageResponse> items,Long nextCursor,boolean hasMore){}
 private RoomResponse dto(ChatRoom r,User u){boolean requester=r.getRequester().getId().equals(u.getId());return new RoomResponse(r.getId(),r.getPost().getId(),r.getPost().getTitle(),requester?r.getPost().getAuthor().getEmail():r.getRequester().getEmail(),canSend(r),r.getUpdatedAt());}
 private MessageResponse dto(ChatMessage m,User u){return new MessageResponse(m.getId(),m.getContent(),m.getSender().getId().equals(u.getId()),m.getClientMessageId(),m.getCreatedAt());}
 @Transactional(isolation=Isolation.READ_COMMITTED)
 public RoomResponse open(Long postId,User user){
  User requester=users.lockById(user.getId()).orElseThrow(()->error(401,"다시 로그인해주세요."));
  Post p=posts.lockById(postId).orElseThrow(()->error(404,"게시글을 찾을 수 없습니다."));
  if(p.getAuthor().getId().equals(user.getId()))throw error(409,"본인에게 문의할 수 없습니다. 받은 문의 목록을 확인해주세요.");
  var existing=rooms.findByPostIdAndRequesterId(postId,user.getId());if(existing.isPresent())return dto(existing.get(),user);
  if(!p.isStudy()||p.hasStarted())throw error(409,"모집이 종료되었거나 문의를 지원하지 않는 게시글입니다.");
  if(1+applications.countByPostIdAndStatus(postId,Application.Status.ACCEPTED)>=p.getCapacity())throw error(409,"정원이 마감되어 새 문의를 시작할 수 없습니다.");
  return dto(rooms.saveAndFlush(new ChatRoom(p,requester)),user);
 }
 public List<RoomResponse> list(User user){return rooms.forUser(user.getId()).stream().map(r->dto(r,user)).toList();}
 public RoomResponse detail(Long id,User user){ChatRoom r=rooms.findById(id).orElseThrow(()->error(404,"대화를 찾을 수 없습니다."));member(r,user);return dto(r,user);}
 public MessagePage history(Long id,long afterId,User user){
  if(afterId<0)throw error(400,"잘못된 메시지 커서입니다.");
  ChatRoom r=rooms.findById(id).orElseThrow(()->error(404,"대화를 찾을 수 없습니다."));member(r,user);
  var batch=messages.findByRoomIdAndIdGreaterThanOrderByIdAsc(id,afterId,PageRequest.of(0,51));boolean more=batch.size()>50;
  var visible=batch.stream().limit(50).toList();return new MessagePage(visible.stream().map(m->dto(m,user)).toList(),visible.isEmpty()?afterId:visible.get(visible.size()-1).getId(),more);
 }
 @Transactional(isolation=Isolation.READ_COMMITTED)
 public MessageResponse send(Long id,String content,String key,User user){
  ChatRoom r=rooms.lockById(id).orElseThrow(()->error(404,"대화를 찾을 수 없습니다."));member(r,user);
  var prior=messages.findByRoomIdAndSenderIdAndClientMessageId(id,user.getId(),key);if(prior.isPresent()){if(!prior.get().getContent().equals(content.strip()))throw error(409,"같은 전송 번호로 다른 메시지를 보낼 수 없습니다.");return dto(prior.get(),user);}
  if(!canSend(r))throw error(409,"모임이 시작되어 대화는 조회만 가능합니다.");
  r.touch();return dto(messages.saveAndFlush(new ChatMessage(r,user,content.strip(),key)),user);
 }
}
