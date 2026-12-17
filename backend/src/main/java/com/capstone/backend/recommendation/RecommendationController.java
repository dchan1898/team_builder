package com.capstone.backend.recommendation;

import com.capstone.backend.common.SessionUsers;
import com.capstone.ai.assessment.Stage;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {
    private final RecommendationService recommendations;
    private final SessionUsers sessions;
    public RecommendationController(RecommendationService recommendations,SessionUsers sessions) {
        this.recommendations=recommendations; this.sessions=sessions;
    }
    @GetMapping("/me")
    public RecommendationResponse mine(HttpSession session, @RequestParam(name="stage",required=false) Stage stage) {
        return recommendations.forViewer(sessions.require(session),stage);
    }
}
