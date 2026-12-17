package com.capstone.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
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
@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private MockHttpSession registerAndLogin() throws Exception {
        String email = UUID.randomUUID() + "@ut.ac.kr";
        String body = json.writeValueAsString(Map.of("email", email, "password", "test-password", "university", "KNUT", "nickname", "테스트"));
        com.capstone.backend.support.AuthTestSupport.registerVerified(mvc,json,body);
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk());
        return session;
    }

    @Test
    void sessionProfileAndPostFlow() throws Exception {
        mvc.perform(get("/api/profile/me")).andExpect(status().isUnauthorized());
        MockHttpSession session = registerAndLogin();
        var fields = Map.of("name", "테스트", "university", "테스트대학교", "major", "컴퓨터공학",
            "desiredRole", "백엔드", "techStack", "Java", "introduction", "팀원 모집",
            "availability", "평일 오후", "profileVisibility", "공개");
        String profile = json.writeValueAsString(fields);
        mvc.perform(get("/api/profile/me").session(session))
            .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("테스트"));
        mvc.perform(put("/api/profile/me").session(session).contentType(MediaType.APPLICATION_JSON).content(profile))
            .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("테스트"));
        mvc.perform(get("/api/profile/me").session(session))
            .andExpect(status().isOk()).andExpect(content().json(profile));
        String result = mvc.perform(post("/api/posts").session(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\"프로젝트\",\"contents\":\"팀원 모집\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.attachments").doesNotExist())
            .andReturn().getResponse().getContentAsString();
        long id = json.readTree(result).get("id").asLong();
        mvc.perform(get("/api/posts/" + id).session(session))
            .andExpect(status().isOk()).andExpect(jsonPath("$.contents").value("팀원 모집"));
        mvc.perform(get("/api/posts").session(session)).andExpect(status().isOk());
        mvc.perform(delete("/api/posts/" + id).session(session)).andExpect(status().isMethodNotAllowed());
        mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isNoContent());
        mvc.perform(get("/api/profile/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidInputAndDuplicateAccountAreClientErrors() throws Exception {
        String email = UUID.randomUUID() + "@ut.ac.kr";
        String body = json.writeValueAsString(Map.of("email", email, "password", "test-password", "university", "KNUT", "nickname", "테스트"));
        com.capstone.backend.support.AuthTestSupport.registerVerified(mvc,json,body);
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.message").exists());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("email", email, "password", "wrong-password"))))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"invalid\",\"password\":\"\"}"))
            .andExpect(status().isBadRequest());
        MockHttpSession session = registerAndLogin();
        mvc.perform(put("/api/profile/me").session(session).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "test", "university", "", "major", "", "desiredRole", "", "techStack", "",
                "introduction", "x".repeat(1001), "availability", "", "profileVisibility", ""))))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/posts").session(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"title\":\" \" ,\"contents\":\"test\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void newProfileFieldsRejectMissingAndOversizedValues() throws Exception {
        MockHttpSession session = registerAndLogin();
        var fields = new java.util.HashMap<String, String>();
        for (String key : java.util.List.of("name", "university", "major", "desiredRole",
                "techStack", "introduction", "availability", "profileVisibility")) fields.put(key, "");
        for (String key : java.util.List.of("university", "desiredRole", "availability", "profileVisibility")) {
            fields.remove(key);
            mvc.perform(put("/api/profile/me").session(session).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
            fields.put(key, "x".repeat(256));
            mvc.perform(put("/api/profile/me").session(session).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(fields))).andExpect(status().isBadRequest());
            fields.put(key, "");
        }
    }

    @Test
    void removedAttachmentEndpointsAreUnavailable() throws Exception {
        MockHttpSession session = registerAndLogin();
        mvc.perform(post("/api/posts").session(session).contentType(MediaType.MULTIPART_FORM_DATA)
            .param("title", "test").param("contents", "test"))
            .andExpect(status().isUnsupportedMediaType());
        mvc.perform(get("/api/posts/1/attachments/1").session(session)).andExpect(status().isNotFound());
    }
}
