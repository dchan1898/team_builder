package com.capstone.backend.grading;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ShortAnswerGradingControllerTest {
    @Autowired MockMvc mvc;

    @Test void unauthenticatedUserCannotUseGradingEndpoint() throws Exception {
        mvc.perform(post("/api/grading/short-answer").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"questionId\":\"Q-PY-BAS-01-001\",\"answer\":\"guess\"}"))
            .andExpect(status().isUnauthorized());
    }
}
