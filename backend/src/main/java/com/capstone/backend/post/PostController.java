package com.capstone.backend.post;
import com.capstone.backend.common.SessionUsers;
import com.capstone.backend.study.StudyService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController
@RequestMapping("/api/posts")
public class PostController {
    private final PostRepository posts;private final SessionUsers sessions;private final StudyService studies;
    public PostController(PostRepository posts,SessionUsers sessions,StudyService studies) {this.posts=posts;this.sessions=sessions;this.studies=studies;}
    @GetMapping @Transactional(readOnly=true)
    public List<PostResponse> list(HttpSession session) {
        var user=sessions.require(session);
        return posts.findAll(Sort.by(Sort.Direction.DESC,"id")).stream().map(p->studies.response(p,user)).toList();
    }
    @GetMapping("/{id}") @Transactional(readOnly=true)
    public PostResponse detail(@PathVariable Long id,HttpSession session) {
        var user=sessions.require(session);
        return studies.response(studies.requirePost(id),user);
    }
    @PostMapping(consumes=MediaType.APPLICATION_JSON_VALUE) @ResponseStatus(HttpStatus.CREATED)
    public PostResponse create(@Valid @RequestBody CreatePostRequest request,HttpSession session) {return studies.create(request,sessions.require(session));}
}
