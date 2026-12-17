package com.capstone.backend.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public final class AuthTestSupport {
    public static void registerVerified(MockMvc mvc, ObjectMapper json, String body) throws Exception {
        var session = new MockHttpSession();
        mvc.perform(post("/api/auth/signup").session(session).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
        var email = json.readTree(body).path("email").asText();
        mvc.perform(post("/api/auth/email/verify").session(session).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(java.util.Map.of("code", TestEmailConfiguration.CODES.get(email)))))
            .andExpect(status().isOk());
    }
}
