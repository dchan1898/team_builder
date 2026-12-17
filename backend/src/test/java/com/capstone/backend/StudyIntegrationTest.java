package com.capstone.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.capstone.backend.user.UserRepository;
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
class StudyIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    private MockHttpSession user() throws Exception {
        return user("테스트");
    }
    private MockHttpSession user(String nickname) throws Exception {
        var s=new MockHttpSession();String email=UUID.randomUUID()+"@ut.ac.kr";
        var data=json.writeValueAsString(Map.of("email",email,"password","test-password","university","KNUT","nickname",nickname));
        com.capstone.backend.support.AuthTestSupport.registerVerified(mvc,json,data);
        mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON).content(data)).andExpect(status().isOk());return s;
    }
    private Map<String,Object> payload(int capacity) {
        var m=new HashMap<String,Object>();m.put("title","스터디");m.put("contents","공동 학습");m.put("topic","파이썬 기초");
        m.put("goal","함수 연습");m.put("tags",List.of("함수","파이썬"));m.put("startAt","2035-12-01T14:00:00+09:00");m.put("endAt","2035-12-01T15:00:00+09:00");
        m.put("location","충주 도서관");m.put("capacity",capacity);return m;
    }
    private long create(MockHttpSession s,int capacity) throws Exception {
        var r=mvc.perform(post("/api/posts").session(s).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload(capacity))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.capacity").value(capacity))
            .andExpect(jsonPath("$.confirmedCount").value(1)).andExpect(jsonPath("$.contents").value("공동 학습"))
            .andExpect(jsonPath("$.canManage").value(true)).andExpect(jsonPath("$.tags[0]").value("함수"))
            .andReturn().getResponse().getContentAsString();return json.readTree(r).get("id").asLong();
    }
    private long apply(long id,MockHttpSession s) throws Exception {
        String r=mvc.perform(post("/api/posts/"+id+"/applications").session(s)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING")).andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("id").asLong();
    }
    private int change(long id,MockHttpSession s,String next) throws Exception {
        return mvc.perform(patch("/api/applications/"+id).session(s).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("status",next)))).andReturn().getResponse().getStatus();
    }
    private void assertPostAuthor(long id,MockHttpSession owner,MockHttpSession viewer,String author) throws Exception {
        mvc.perform(get("/api/posts/"+id).session(viewer))
            .andExpect(status().isOk()).andExpect(jsonPath("$.author").value(author));
        mvc.perform(get("/api/posts").session(viewer))
            .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == "+id+")].author")
                .value(org.hamcrest.Matchers.contains(author)));
        mvc.perform(get("/api/study-groups/me").session(owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == "+id+")].author")
                .value(org.hamcrest.Matchers.contains(author)));
    }
    @Test void postAuthorUsesNicknameWithLegacyEmailFallback() throws Exception {
        var owner=user("공부친구");var viewer=user("다른친구");
        String result=mvc.perform(post("/api/posts").session(owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload(2))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.author").value("공부친구"))
            .andReturn().getResponse().getContentAsString();
        var created=json.readTree(result);long id=created.get("id").asLong();
        var author=users.findById(created.get("authorId").asLong()).orElseThrow();
        assertPostAuthor(id,owner,viewer,"공부친구");

        author.setNickname("  새닉네임  ");users.saveAndFlush(author);
        assertPostAuthor(id,owner,viewer,"새닉네임");

        author.setNickname("   ");users.saveAndFlush(author);
        assertPostAuthor(id,owner,viewer,author.getEmail());
        author.setNickname(null);users.saveAndFlush(author);
        assertPostAuthor(id,owner,viewer,author.getEmail());
    }
    @Test void negotiableTimeAndPlaceSupportRecruitmentAndParticipation() throws Exception {
        var owner=user();var applicant=user();
        var fields=payload(2);fields.put("startAt",null);fields.put("endAt",null);fields.put("location","추후 협의");
        String result=mvc.perform(post("/api/posts").session(owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(fields)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.recruitmentStatus").value("OPEN"))
            .andExpect(jsonPath("$.startAt").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.endAt").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.location").value("추후 협의"))
            .andReturn().getResponse().getContentAsString();
        long id=json.readTree(result).get("id").asLong();
        long application=apply(id,applicant);
        assertEquals(200,change(application,owner,"ACCEPTED"));
        mvc.perform(get("/api/posts/"+id).session(applicant))
            .andExpect(status().isOk()).andExpect(jsonPath("$.recruitmentStatus").value("FULL"));
        assertEquals(200,change(application,applicant,"CANCELLED"));
        mvc.perform(get("/api/posts/"+id).session(owner))
            .andExpect(jsonPath("$.recruitmentStatus").value("OPEN"));
        fields=payload(2);fields.put("location","추후 협의");
        mvc.perform(post("/api/posts").session(owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(fields)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.startAt").isNotEmpty())
            .andExpect(jsonPath("$.location").value("추후 협의"));
        fields=payload(2);fields.put("startAt",null);fields.put("endAt",null);
        mvc.perform(post("/api/posts").session(owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(fields)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.location").value("충주 도서관"));
        for(String missing:List.of("startAt","endAt")) {
            fields=payload(2);fields.put(missing,null);
            mvc.perform(post("/api/posts").session(owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
        }
    }
    @Test void structuredStudyAndParticipationLifecycle() throws Exception {
        var owner=user();var applicant=user();var other=user();long id=create(owner,2);
        mvc.perform(post("/api/posts/"+id+"/applications")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/posts/"+id+"/applications").session(owner)).andExpect(status().isConflict());
        long a=apply(id,applicant);
        mvc.perform(post("/api/posts/"+id+"/applications").session(applicant)).andExpect(status().isConflict());
        mvc.perform(get("/api/posts/"+id+"/applications").session(other)).andExpect(status().isForbidden());
        assertEquals(403,change(a,other,"ACCEPTED"));assertEquals(200,change(a,owner,"ACCEPTED"));
        assertEquals(409,change(a,owner,"ACCEPTED"));
        mvc.perform(get("/api/posts/"+id).session(applicant)).andExpect(jsonPath("$.recruitmentStatus").value("FULL"))
            .andExpect(jsonPath("$.confirmedCount").value(2)).andExpect(jsonPath("$.myApplicationStatus").value("ACCEPTED"));
        mvc.perform(get("/api/study-groups/me").session(applicant)).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(post("/api/posts/"+id+"/applications").session(other)).andExpect(status().isConflict());
        assertEquals(403,change(a,owner,"CANCELLED"));assertEquals(200,change(a,applicant,"CANCELLED"));
        mvc.perform(get("/api/posts/"+id).session(owner)).andExpect(jsonPath("$.confirmedCount").value(1)).andExpect(jsonPath("$.recruitmentStatus").value("OPEN"));
        mvc.perform(get("/api/study-groups/me").session(applicant)).andExpect(jsonPath("$.length()").value(0));
        long otherApp=apply(id,other);assertEquals(200,change(otherApp,owner,"REJECTED"));
        mvc.perform(get("/api/applications/me").session(other)).andExpect(jsonPath("$[0].status").value("REJECTED"));
        mvc.perform(get("/api/posts/"+id+"/applications").session(owner)).andExpect(jsonPath("$.length()").value(2));
    }
    @Test void validatesDatesFieldsAndLegacyPosts() throws Exception {
        var u=user();var fields=payload(2);fields.put("capacity",5);
        mvc.perform(post("/api/posts").session(u).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
        fields=payload(2);fields.remove("location");
        mvc.perform(post("/api/posts").session(u).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
        fields=payload(2);fields.put("endAt","2035-12-01T13:00:00+09:00");
        mvc.perform(post("/api/posts").session(u).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
        fields=payload(2);fields.put("startAt",OffsetDateTime.now().minusHours(1).toString());
        mvc.perform(post("/api/posts").session(u).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
        var response=mvc.perform(post("/api/posts").session(u).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"기존 글\",\"contents\":\"본문\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.recruitmentStatus").value("LEGACY")).andReturn().getResponse().getContentAsString();
        long id=json.readTree(response).get("id").asLong();
        mvc.perform(post("/api/posts/"+id+"/applications").session(user())).andExpect(status().isConflict());
    }
    private List<Integer> race(Callable<Integer> a,Callable<Integer> b) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
        try {var fa=pool.submit(()->{gate.await();return a.call();});var fb=pool.submit(()->{gate.await();return b.call();});gate.countDown();return List.of(fa.get(15,TimeUnit.SECONDS),fb.get(15,TimeUnit.SECONDS));}
        finally{pool.shutdownNow();}
    }
    @Test void lastSeatConcurrentAcceptanceAllowsOnlyOne() throws Exception {
        var owner=user();var first=user();var second=user();long post=create(owner,2);
        long a=apply(post,first),b=apply(post,second);
        var results=race(()->change(a,owner,"ACCEPTED"),()->change(b,owner,"ACCEPTED"));
        assertEquals(1,results.stream().filter(s->s==200).count());assertEquals(1,results.stream().filter(s->s==409).count());
        mvc.perform(get("/api/posts/"+post).session(owner)).andExpect(jsonPath("$.confirmedCount").value(2));
    }
    @Test void sameApplicantConcurrentAcceptanceBlocksTimeOverlap() throws Exception {
        var ownerA=user();var ownerB=user();var applicant=user();
        long p=create(ownerA,4),q=create(ownerB,4),a=apply(p,applicant),b=apply(q,applicant);
        var results=race(()->change(a,ownerA,"ACCEPTED"),()->change(b,ownerB,"ACCEPTED"));
        assertEquals(1,results.stream().filter(s->s==200).count());assertEquals(1,results.stream().filter(s->s==409).count());
        mvc.perform(get("/api/study-groups/me").session(applicant)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(post("/api/posts").session(applicant).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload(4)))).andExpect(status().isConflict());
    }
}
