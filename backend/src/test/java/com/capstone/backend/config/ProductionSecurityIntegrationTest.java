package com.capstone.backend.config;
import com.capstone.backend.support.TestEmailConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("prod") @Import(TestEmailConfiguration.class)
class ProductionSecurityIntegrationTest {
 @Autowired MockMvc mvc; @Autowired ObjectMapper json;
 @Test void csrfAndSessionAccessAreRequiredForProductionApis() throws Exception {
  mvc.perform(get("/api/profile/me")).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/diagnoses/catalog").header("X-Local-Diagnosis", "true")).andExpect(status().isUnauthorized());
  mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
  String email=UUID.randomUUID()+"@ut.ac.kr";
  String body=json.writeValueAsString(Map.of("email",email,"password","test-password","university","KNUT","nickname","테스트"));
  mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
  var session=new MockHttpSession();
  mvc.perform(post("/api/auth/signup").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
  mvc.perform(post("/api/auth/login").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
  mvc.perform(get("/api/profile/me").session(session)).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/auth/email/verify").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("code",TestEmailConfiguration.CODES.get(email))))).andExpect(status().isOk());
  mvc.perform(get("/api/profile/me").session(session)).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/auth/login").with(csrf()).session(session).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
  mvc.perform(get("/api/profile/me").session(session)).andExpect(status().isOk());
  mvc.perform(get("/api/diagnoses/catalog").session(session).header("X-Local-Diagnosis", "true")).andExpect(status().isForbidden());
  mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isForbidden());
  mvc.perform(post("/api/auth/logout").with(csrf()).session(session)).andExpect(status().isNoContent());
 }
}
