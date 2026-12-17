package com.capstone.backend.config;

import java.util.Map;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Single token endpoint for all session-cookie profiles. */
@RestController

public class ProductionCsrfController {
    @GetMapping("/api/auth/csrf")
    public Map<String,String> token(CsrfToken token) {
        return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
    }
}
