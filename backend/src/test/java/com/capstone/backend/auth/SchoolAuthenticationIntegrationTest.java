package com.capstone.backend.auth;

import com.capstone.backend.support.TestEmailConfiguration;
import com.capstone.backend.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @Import(TestEmailConfiguration.class)
class SchoolAuthenticationIntegrationTest {
 @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired UserRepository users;
 @Autowired EntityManager em; @Autowired TransactionTemplate tx;
 record Account(String email, String body, MockHttpSession session) {}
 String body(String email, String university, String nickname, String password) throws Exception {
  return json.writeValueAsString(Map.of("email",email,"university",university,"nickname",nickname,"password",password));
 }
 Account signup() throws Exception {
  String email=UUID.randomUUID()+"@ut.ac.kr";
  String body=body(email,"KNUT","인증테스트","test-password");
  var session=new MockHttpSession();
  String original=session.getId();
  mvc.perform(post("/api/auth/signup").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
  assertNotEquals(original,session.getId());
  assertNotNull(session.getAttribute("PENDING_USER_ID"));
  assertNull(session.getAttribute("LOGIN_USER_ID"));
  return new Account(email,body,session);
 }
 void verify(Account a,String code,int status) throws Exception {
  mvc.perform(post("/api/auth/email/verify").with(csrf()).session(a.session()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("code",code))))
    .andExpect(status().is(status));
 }
 @Test void verifiedFlowProtectsExistingApisAndRequiresFreshLogin() throws Exception {
  Account a=signup();
  mvc.perform(post("/api/auth/login").with(csrf()).session(a.session()).contentType(MediaType.APPLICATION_JSON).content(a.body())).andExpect(status().isForbidden());
  for(String path:new String[]{"/api/profile/me","/api/posts","/api/study-groups/me","/api/chat-rooms","/api/diagnoses/catalog","/api/recommendations/me"})
   mvc.perform(get(path).session(a.session())).andExpect(status().isUnauthorized());
  verify(a,TestEmailConfiguration.CODES.get(a.email()),200);
  var user=users.findByEmail(a.email()).orElseThrow();assertTrue(user.isEmailVerified());assertEquals("KNUT",user.getVerifiedSchool());
  assertNull(a.session().getAttribute("PENDING_USER_ID"));assertNull(a.session().getAttribute("LOGIN_USER_ID"));
  mvc.perform(post("/api/auth/login").with(csrf()).session(a.session()).contentType(MediaType.APPLICATION_JSON).content(a.body())).andExpect(status().isOk());
  mvc.perform(get("/api/profile/me").session(a.session())).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("인증테스트"));
  mvc.perform(post("/api/auth/logout").with(csrf()).session(a.session())).andExpect(status().isNoContent());
  mvc.perform(get("/api/posts")).andExpect(status().isUnauthorized());
 }
 @Test void failedDeliveryRollsBackRegistration() throws Exception {
  String email=UUID.randomUUID()+"@ut.ac.kr";var session=new MockHttpSession();
  TestEmailConfiguration.FAIL_EMAILS.add(email);
  try {
   mvc.perform(post("/api/auth/signup").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON)
    .content(body(email,"KNUT","테스트","test-password"))).andExpect(status().isServiceUnavailable());
   assertFalse(users.existsByEmail(email));assertNull(session.getAttribute("PENDING_USER_ID"));
  } finally { TestEmailConfiguration.FAIL_EMAILS.remove(email); }
 }
 @Test void invalidDomainSchoolNicknameAndPasswordAreRejected() throws Exception {
  for(String payload:new String[]{body("a@example.com","KNUT","테스트","pass"),body("a@ut.ac.kr","KONKUK_GLOCAL","테스트","pass"),body("a@ut.ac.kr","KNUT"," ","pass"),body("a@ut.ac.kr","KNUT","테스트","가".repeat(25))})
   mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isBadRequest());
 }
 @Test void failureCountPersistsAndResendInvalidatesPreviousChallenge() throws Exception {
  Account a=signup();String code=TestEmailConfiguration.CODES.get(a.email());String wrong=code.equals("000000")?"111111":"000000";
  for(int i=0;i<5;i++)verify(a,wrong,400);
  verify(a,code,429);
  mvc.perform(post("/api/auth/email/resend").with(csrf()).session(a.session())).andExpect(status().isTooManyRequests());
  long id=users.findByEmail(a.email()).orElseThrow().getId();
  tx.executeWithoutResult(s->em.createQuery("update EmailVerification e set e.issuedAt=:time where e.user.id=:id").setParameter("time",LocalDateTime.now().minusMinutes(2)).setParameter("id",id).executeUpdate());
  mvc.perform(post("/api/auth/email/resend").with(csrf()).session(a.session())).andExpect(status().isNoContent());
  verify(a,TestEmailConfiguration.CODES.get(a.email()),200);
  verify(a,code,401);
 }
 @Test void expiredCodeAndMissingPendingSessionAreRejected() throws Exception {
  Account a=signup();long id=users.findByEmail(a.email()).orElseThrow().getId();
  tx.executeWithoutResult(s->em.createQuery("update EmailVerification e set e.expiresAt=:time where e.user.id=:id").setParameter("time",LocalDateTime.now().minusSeconds(1)).setParameter("id",id).executeUpdate());
  verify(a,TestEmailConfiguration.CODES.get(a.email()),400);
  mvc.perform(post("/api/auth/email/resend").with(csrf())).andExpect(status().isUnauthorized());
 }
 @Test void csrfRequiredAndOnlySchoolMailCanBecomeVerified() throws Exception {
  mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
  mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body("csrf@ut.ac.kr","KNUT","테스트","pass"))).andExpect(status().isForbidden());
  String email=UUID.randomUUID()+"@kku.ac.kr";var session=new MockHttpSession();
  String payload=body("  "+email.toUpperCase()+"  ","KONKUK_GLOCAL"," 글로컬 ","pass");
  mvc.perform(post("/api/auth/signup").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isCreated());
  verify(new Account(email,payload,session),TestEmailConfiguration.CODES.get(email),200);
  assertEquals("KONKUK_GLOCAL",users.findByEmail(email).orElseThrow().getVerifiedSchool());
 }
}
