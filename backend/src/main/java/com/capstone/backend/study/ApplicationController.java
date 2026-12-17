package com.capstone.backend.study;
import com.capstone.backend.common.SessionUsers;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.List;
@RestController
@RequestMapping("/api")
public class ApplicationController {
    private final StudyService studies;private final SessionUsers sessions;
    public ApplicationController(StudyService studies,SessionUsers sessions) {this.studies=studies;this.sessions=sessions;}
    @PostMapping("/posts/{postId}/applications") @ResponseStatus(HttpStatus.CREATED)
    public StudyService.ApplicationResponse apply(@PathVariable Long postId,HttpSession session) {return studies.apply(postId,sessions.require(session));}
    public record UpdateRequest(@NotNull Application.Status status) {}
    @PatchMapping("/applications/{id}")
    public StudyService.ApplicationResponse update(@PathVariable Long id,@Valid @RequestBody UpdateRequest request,HttpSession session) {return studies.update(id,request.status(),sessions.require(session));}
    @GetMapping("/applications/me")
    public List<StudyService.ApplicationResponse> mine(HttpSession session) {return studies.mine(sessions.require(session));}
    @GetMapping("/posts/{postId}/applications")
    public List<StudyService.ApplicationResponse> list(@PathVariable Long postId,HttpSession session) {return studies.applicants(postId,sessions.require(session));}
    @GetMapping("/study-groups/me")
    public java.util.List<com.capstone.backend.post.PostResponse> groups(HttpSession session) {return studies.myStudies(sessions.require(session));}
}
