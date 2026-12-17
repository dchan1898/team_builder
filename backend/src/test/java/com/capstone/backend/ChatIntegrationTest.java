package com.capstone.backend;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.capstone.backend.post.PostRepository;
import com.capstone.backend.chat.ChatRoomRepository;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@org.springframework.context.annotation.Import(com.capstone.backend.support.LegacyAuthTestConfiguration.class)
@SpringBootTest @AutoConfigureMockMvc
class ChatIntegrationTest {
 @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired PostRepository posts;@Autowired ChatRoomRepository rooms;
 private MockHttpSession user() throws Exception {var s=new MockHttpSession();String data=json.writeValueAsString(Map.of("email",UUID.randomUUID()+"@ut.ac.kr","password","test-password","university","KNUT","nickname","테스트"));com.capstone.backend.support.AuthTestSupport.registerVerified(mvc,json,data);mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON).content(data)).andExpect(status().isOk());return s;}
 private long study(MockHttpSession owner) throws Exception {var data=Map.of("title","문의 테스트","contents","질문 환영","topic","파이썬 기초","tags",List.of("함수"),"goal","함수 풀이","startAt","2035-12-01T14:00:00+09:00","endAt","2035-12-01T15:00:00+09:00","location","충주","capacity",2);var r=mvc.perform(post("/api/posts").session(owner).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();return json.readTree(r).get("id").asLong();}
 private long open(long post,MockHttpSession user) throws Exception {return json.readTree(mvc.perform(post("/api/posts/"+post+"/chat-room").session(user)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();}
 private org.springframework.test.web.servlet.ResultActions send(long room,MockHttpSession s,String text,String key) throws Exception {return mvc.perform(post("/api/chat-rooms/"+room+"/messages").session(s).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("content",text,"clientMessageId",key))));}
 @Test void privateConversationAndRetryPreserveOneMessage() throws Exception {var owner=user();var requester=user();var outsider=user();long post=study(owner);long room=open(post,requester);assertEquals(room,open(post,requester));
  mvc.perform(post("/api/posts/"+post+"/chat-room").session(owner)).andExpect(status().isConflict());
  mvc.perform(get("/api/chat-rooms/"+room)).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/chat-rooms/"+room).session(outsider)).andExpect(status().isForbidden());
  mvc.perform(get("/api/chat-rooms/"+room+"/messages").session(outsider)).andExpect(status().isForbidden());
  send(room,outsider,"공격","outsider").andExpect(status().isForbidden());
  send(room,requester,"함수 초보도 참여할 수 있나요?","retry-1").andExpect(status().isOk()).andExpect(jsonPath("$.mine").value(true));
  send(room,requester,"함수 초보도 참여할 수 있나요?","retry-1").andExpect(status().isOk());
  send(room,requester,"다른 내용","retry-1").andExpect(status().isConflict());
  send(room,owner,"네 가능합니다.","reply-1").andExpect(status().isOk());
  mvc.perform(get("/api/chat-rooms/"+room+"/messages").session(owner)).andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.items[0].mine").value(false)).andExpect(jsonPath("$.hasMore").value(false));
  mvc.perform(get("/api/chat-rooms").session(requester)).andExpect(jsonPath("$[0].postId").value(post));
  mvc.perform(get("/api/chat-rooms").session(outsider)).andExpect(jsonPath("$.length()").value(0));
  send(room,owner," ","blank").andExpect(status().isBadRequest());send(room,owner,"x".repeat(2001),"long").andExpect(status().isBadRequest());
  mvc.perform(get("/api/chat-rooms/"+room+"/messages?afterId=-1").session(owner)).andExpect(status().isBadRequest());
 }
 @Test void cursorPaginationAndStartedStudyReadOnly() throws Exception {var owner=user();var requester=user();long post=study(owner),room=open(post,requester);
  for(int i=0;i<51;i++)send(room,requester,"message "+i,"page-"+i).andExpect(status().isOk());
  var raw=mvc.perform(get("/api/chat-rooms/"+room+"/messages").session(owner)).andExpect(jsonPath("$.items.length()").value(50)).andExpect(jsonPath("$.hasMore").value(true)).andReturn().getResponse().getContentAsString();
  long cursor=json.readTree(raw).get("nextCursor").asLong();
  mvc.perform(get("/api/chat-rooms/"+room+"/messages?afterId="+cursor).session(owner)).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].content").value("message 50"));
  var p=posts.findById(post).orElseThrow();p.configureStudy(p.getTopic(),p.getGoal(),OffsetDateTime.now().minusMinutes(2),OffsetDateTime.now().plusHours(1),p.getLocation(),p.getCapacity(),List.of("함수"));posts.saveAndFlush(p);
  mvc.perform(get("/api/chat-rooms/"+room).session(owner)).andExpect(jsonPath("$.canSend").value(false));
  send(room,owner,"늦은 메시지","late").andExpect(status().isConflict());assertEquals(room,open(post,requester));
  mvc.perform(post("/api/posts/"+post+"/chat-room").session(user())).andExpect(status().isConflict());
 }
 @Test void concurrentOpenReusesRoom() throws Exception {var owner=user();var requester=user();long post=study(owner);var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);try{var a=pool.submit(()->{start.await();return open(post,requester);});var b=pool.submit(()->{start.await();return open(post,requester);});start.countDown();assertEquals(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));}finally{pool.shutdownNow();}}
 @Test void negotiableScheduleKeepsQuestionsWritable() throws Exception {
  var owner=user();var requester=user();long id=study(owner);
  var p=posts.findById(id).orElseThrow();
  p.configureStudy(p.getTopic(),p.getGoal(),null,null,"추후 협의",p.getCapacity(),List.of("함수"));
  posts.saveAndFlush(p);
  long room=open(id,requester);
  mvc.perform(get("/api/chat-rooms/"+room).session(owner))
   .andExpect(status().isOk()).andExpect(jsonPath("$.canSend").value(true));
  send(room,requester,"언제 어디서 만날까요?","negotiable-question").andExpect(status().isOk());
  send(room,owner,"함께 이야기해서 정해요.","negotiable-reply").andExpect(status().isOk());
  mvc.perform(get("/api/chat-rooms/"+room+"/messages").session(requester))
   .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
 }
}
