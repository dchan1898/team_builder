package com.capstone.backend;

import com.capstone.backend.learning.LearningStateService;
import com.capstone.backend.learning.UserStageState;
import com.capstone.backend.learning.UserStageStateRepository;
import com.capstone.backend.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.springframework.context.annotation.Import(com.capstone.backend.support.LegacyAuthTestConfiguration.class)
@SpringBootTest @AutoConfigureMockMvc
class RecommendationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired com.capstone.backend.post.PostRepository posts;
    @Autowired LearningStateService learning;
    @Autowired UserStageStateRepository states;

    private record Account(MockHttpSession session, String email) {}
    private Account account() throws Exception {
        return account(UUID.randomUUID()+"@ut.ac.kr");
    }
    private Account account(String email) throws Exception {
        // Recommendation fixture identities are test-only and cannot pass school signup.
        // Keep production signup policy intact; seed only these synthetic test records.
        if (email.endsWith("@example.invalid")) {
            var user = new com.capstone.backend.user.User(email, "!TEST_FIXTURE_NO_LOGIN");
            user.verifyEmail();
            users.saveAndFlush(user);
            var session = new MockHttpSession();
            session.setAttribute(com.capstone.backend.common.SessionUsers.LOGIN_USER_ID, user.getId());
            return new Account(session, email);
        }
        String body=json.writeValueAsString(Map.of("email",email,"password","test-password","university","KNUT","nickname","테스트"));
        com.capstone.backend.support.AuthTestSupport.registerVerified(mvc,json,body);
        var session=new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session)
            .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk());
        return new Account(session,email);
    }
    private long create(Account account,String mode) throws Exception {
        Map<String,Object> data=new HashMap<>();
        data.put("title","파이썬 스터디");
        data.put("contents","공동 학습");
        data.put("topic","파이썬 기초");
        data.put("goal","함께 공부하기");
        data.put("startAt","2035-12-01T14:00:00+09:00");
        data.put("endAt","2035-12-01T15:00:00+09:00");
        data.put("location","충주");
        data.put("capacity",3);
        data.put("tags",List.of("파이썬"));
        data.put("studyMode",mode);
        var response=mvc.perform(post("/api/posts").session(account.session)
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.studyMode").value(mode))
            .andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("id").asLong();
    }
    private void fixtureState(Account account, int reached, double... probabilities) {
        var user=users.findByEmail(account.email).orElseThrow();
        String key=account.email.substring("fixture-rec-v1-".length(),account.email.indexOf('@'));
        for(int stage=1;stage<reached;stage++)
            states.save(new UserStageState(user,stage,probabilities[stage-1],probabilities[stage-1],"fixture-recommendation-v1"));
        learning.recordFinalized(user,reached,"fixture-recommendation-v1:"+key,"fixture-observation-001",
            .1,probabilities[reached-1],probabilities[reached-1],"fixture-recommendation-v1");
    }
    @Test void fixtureUnlocksAndSameStageRecommendationBasisAreEnforced() throws Exception {
        String[] stageNames={"BASIC","BEGINNER","INTERMEDIATE","ADVANCED"};
        Account[] viewers=new Account[4];
        for(int n=0;n<4;n++) {
            viewers[n]=account("fixture-rec-v1-viewer-"+stageNames[n].toLowerCase(Locale.ROOT)+"@example.invalid");
            double[] pl=Arrays.copyOf(new double[]{.68,.60,.65,.75},n+1);
            fixtureState(viewers[n],n+1,pl);
            var catalog=mvc.perform(get("/api/diagnoses/catalog").session(viewers[n].session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            var entries=json.readTree(catalog);
            for(int i=0;i<4;i++) {
                org.junit.jupiter.api.Assertions.assertEquals(i<=n,entries.get(i).path("levelUnlocked").asBoolean());
                org.junit.jupiter.api.Assertions.assertEquals(i<n,entries.get(i).path("promotionUnlocked").asBoolean());
                org.junit.jupiter.api.Assertions.assertEquals(0,entries.get(i).path("levelCompleted").asInt());
                org.junit.jupiter.api.Assertions.assertEquals(0,entries.get(i).path("promotionCompleted").asInt());
            }
            mvc.perform(get("/api/diagnoses/me").session(viewers[n].session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
            mvc.perform(get("/api/recommendations/me").session(viewers[n].session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.basisStage").value(stageNames[n]))
                .andExpect(jsonPath("$.unlockedStages.length()").value(n+1));
            for(int i=n+1;i<4;i++) mvc.perform(get("/api/recommendations/me").session(viewers[n].session)
                .param("stage",stageNames[i])).andExpect(status().isForbidden());
        }
        Account ordinary=account();
        learning.recordFinalized(users.findByEmail(ordinary.email).orElseThrow(),4,"real-test","q1",.3,.9,.9,"2.3.0");
        mvc.perform(get("/api/diagnoses/catalog").session(ordinary.session))
            .andExpect(status().isOk()).andExpect(jsonPath("$[3].levelUnlocked").value(false));
        mvc.perform(get("/api/recommendations/me").session(ordinary.session).param("stage","ADVANCED"))
            .andExpect(status().isForbidden());
        Account a=account("fixture-rec-v1-g97-m01@example.invalid");
        Account b=account("fixture-rec-v1-g97-m02@example.invalid");
        fixtureState(a,2,.82,.40);
        fixtureState(b,1,.67);
        long aId=create(a,"GENERAL"), bId=create(b,"GENERAL");
        var beginner=mvc.perform(get("/api/recommendations/me").session(viewers[1].session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var rec=json.readTree(beginner);
        org.junit.jupiter.api.Assertions.assertEquals("BEGINNER",rec.path("basisStage").asText());
        for(String kind:List.of("level","mentor")) {
            var candidate=rec.path(kind).path("items");
            var item=java.util.stream.StreamSupport.stream(candidate.spliterator(),false)
                .filter(x->x.path("postId").asLong()==aId).findFirst().orElseThrow();
            org.junit.jupiter.api.Assertions.assertTrue(item.path("reason").asText().endsWith(kind.equals("level")?"- 0.20":"0.40"));
            org.junit.jupiter.api.Assertions.assertFalse(java.util.stream.StreamSupport.stream(candidate.spliterator(),false)
                .anyMatch(x->x.path("postId").asLong()==bId));
        }
        var earlier=mvc.perform(get("/api/recommendations/me").session(viewers[1].session).param("stage","BASIC"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.basisStage").value("BASIC"))
            .andReturn().getResponse().getContentAsString();
        rec=json.readTree(earlier);
        for(String kind:List.of("level","mentor","topic")) {
            List<Long> ids=new ArrayList<>();
            var candidates=rec.path(kind).path("items");
            candidates.forEach(item->ids.add(item.path("postId").asLong()));
            org.junit.jupiter.api.Assertions.assertTrue(ids.indexOf(bId)>=0 && ids.indexOf(bId)<ids.indexOf(aId));
            var item=java.util.stream.StreamSupport.stream(candidates.spliterator(),false)
                .filter(x->x.path("postId").asLong()==aId).findFirst().orElseThrow();
            org.junit.jupiter.api.Assertions.assertTrue(item.path("reason").asText().endsWith(
                kind.equals("level")?"+ 0.14":kind.equals("mentor")?"0.82":"1"));
        }
    }
    @Test void recommendationRemainsUnavailableWithoutBktObservations() throws Exception {
        Account owner=account();
        create(owner,"GENERAL");
        mvc.perform(get("/api/recommendations/me").session(owner.session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.level.status").value("UNAVAILABLE"))
            .andExpect(jsonPath("$.mentor.status").value("UNAVAILABLE"))
            .andExpect(jsonPath("$.topic.status").value("UNAVAILABLE"));
    }
    @Test void mentorMenteeModeAssignsOnlyWithConfirmedMeasuredMembers() throws Exception {
        Account owner=account(),applicant=account();
        long postId=create(owner,"MENTOR_MENTEE");
        var beforeAssignment=mvc.perform(get("/api/posts/"+postId).session(owner.session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertEquals(0,
            json.readTree(beforeAssignment).path("roles").size());
        var ownerUser=users.findByEmail(owner.email).orElseThrow();
        var applicantUser=users.findByEmail(applicant.email).orElseThrow();
        learning.recordFinalized(ownerUser,1,"attempt-o","q1",.3,.9,.9,"2.3.0");
        learning.recordFinalized(applicantUser,1,"attempt-a","q1",.3,.4,.4,"2.3.0");
        var response=mvc.perform(post("/api/posts/"+postId+"/applications").session(applicant.session))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long application=json.readTree(response).path("id").asLong();
        mvc.perform(patch("/api/applications/"+application).session(owner.session)
            .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACCEPTED\"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/posts/"+postId).session(owner.session))
            .andExpect(jsonPath("$.roles."+ownerUser.getId()).value("MENTOR"))
            .andExpect(jsonPath("$.roles."+applicantUser.getId()).value("MENTEE"));
        mvc.perform(get("/api/recommendations/me").session(applicant.session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.level.status").value("AVAILABLE"))
            .andExpect(jsonPath("$.mentor.items[0].postId").value(postId))
            .andExpect(jsonPath("$.topic.items[0].postId").value(postId));
    }
    @Test void negotiableScheduleRemainsEligibleForRecommendations() throws Exception {
        Account owner=account(),viewer=account();
        learning.recordFinalized(users.findByEmail(owner.email).orElseThrow(),1,"negotiable-owner","q1",.3,.8,.8,"2.3.0");
        learning.recordFinalized(users.findByEmail(viewer.email).orElseThrow(),1,"negotiable-viewer","q1",.3,.7,.7,"2.3.0");
        long id=create(owner,"GENERAL");
        var p=posts.findById(id).orElseThrow();
        p.configureStudy(p.getTopic(),p.getGoal(),null,null,"추후 협의",p.getCapacity(),List.of("파이썬"));
        posts.saveAndFlush(p);
        String result=mvc.perform(get("/api/recommendations/me").session(viewer.session))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var recommendations=json.readTree(result);
        for(String kind:List.of("level","mentor","topic")) {
            org.junit.jupiter.api.Assertions.assertTrue(java.util.stream.StreamSupport
                .stream(recommendations.path(kind).path("items").spliterator(),false)
                .anyMatch(item->item.path("postId").asLong()==id));
        }
    }
}
