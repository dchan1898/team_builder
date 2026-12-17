package com.capstone.backend.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@TestConfiguration
@Import(TestEmailConfiguration.class)
public class LegacyAuthTestConfiguration {
    @Bean MockMvcBuilderCustomizer defaultCsrfForFeatureTests() {
        return builder -> builder.defaultRequest(get("/").with(csrf()));
    }
}
