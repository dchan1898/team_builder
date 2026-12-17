package com.capstone.backend.study;
import com.capstone.backend.post.*;
import com.capstone.backend.user.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.OffsetDateTime;
import java.util.*;
import static com.capstone.backend.study.Application.Status.*;

@Service
@Transactional(readOnly=true)
public class StudyService {
    private final PostRepository posts;
    private final ApplicationRepository applications;
    private final UserRepository users;
    private final StudyRoleAssignmentService roles;
    public StudyService(PostRepository posts,ApplicationRepository applications,UserRepository users,
                        StudyRoleAssignmentService roles) {
        this.posts=posts;this.applications=applications;this.users=users;this.roles=roles;
    }
    public Post requirePost(Long id) { return posts.findById(id).orElseThrow(()->error(404,"게시글을 찾을 수 없습니다.")); }
    private ResponseStatusException error(int status,String message) { return new ResponseStatusException(HttpStatus.valueOf(status),message); }
    private User lockUser(Long id) {return users.lockById(id).orElseThrow(()->error(401,"다시 로그인해주세요."));}
    private Post lockPost(Long id) {return posts.lockById(id).orElseThrow(()->error(404,"게시글을 찾을 수 없습니다."));}
    private void assertNotStarted(Post post) {
        if(!post.isStudy())throw error(409,"이전 일반 게시글에서는 참가 신청을 받지 않습니다. 새 스터디를 작성해주세요.");
        if(post.hasStarted())throw error(409,"이미 시작된 모임입니다.");
    }
    private void assertSchedule(User user,Post post) {
        if(post.getStartAt()==null)return;
        if(applications.countScheduleConflicts(user.getId(),post.getStartAt(),post.getEndAt(),ACCEPTED)>0)
            throw error(409,"같은 시간에 확정되거나 개설한 모임이 있습니다.");
    }
    public int count(Post post) {return 1+(int)applications.countByPostIdAndStatus(post.getId(),ACCEPTED);}
    public PostResponse response(Post p,User viewer) {
        Integer count=p.isStudy()?count(p):null;
        String status=!p.isStudy()?"LEGACY":p.hasStarted()?"CLOSED":count>=p.getCapacity()?"FULL":"OPEN";
        var own=applications.findByPostIdAndApplicantId(p.getId(),viewer.getId());
        String nickname=p.getAuthor().getNickname();
        String authorName=nickname!=null&&!nickname.isBlank()?nickname.strip():p.getAuthor().getEmail();
        return new PostResponse(p.getId(),p.getTitle(),p.getContents(),authorName,p.getDate(),p.getAuthor().getId(),
            p.getTopic(),p.getTags(),p.getGoal(),p.getStartAt(),p.getEndAt(),p.getLocation(),p.getCapacity(),count,status,
            p.getAuthor().getId().equals(viewer.getId()),own.map(a->a.getStatus().name()).orElse(null),p.getStudyMode(),roles.roles(p),roles.candidates(p));
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public PostResponse create(CreatePostRequest request,User viewer) {
        User author=lockUser(viewer.getId());
        Post p=new Post(request.title().trim(),request.contents(),author);
        if(request.hasStudyFields()) {
            request.validateStudy();
            p.configureStudy(request.topic().trim(),request.goal().trim(),request.startAt(),request.endAt(),
                request.location().trim(),request.capacity(),request.tags()==null?List.of():request.tags().stream().map(String::trim).distinct().toList(),request.studyMode());
            assertSchedule(author,p);
        }
        return response(posts.saveAndFlush(p),author);
    }
    public record ApplicationResponse(Long id,Long postId,String postTitle,Long applicantId,String applicant,
        String status,OffsetDateTime createdAt,OffsetDateTime updatedAt) {}
    private ApplicationResponse dto(Application a) {
        return new ApplicationResponse(a.getId(),a.getPost().getId(),a.getPost().getTitle(),a.getApplicant().getId(),
            a.getApplicant().getEmail(),a.getStatus().name(),a.getCreatedAt(),a.getUpdatedAt());
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse apply(Long postId,User viewer) {
        // Every operation acquiring both locks uses applicant/user -> post order.
        User user=lockUser(viewer.getId());Post post=lockPost(postId);assertNotStarted(post);
        if(post.getAuthor().getId().equals(user.getId()))throw error(409,"개설자는 자신의 모임에 신청할 수 없습니다.");
        if(applications.existsByPostIdAndApplicantId(postId,user.getId()))throw error(409,"이미 신청 이력이 있습니다.");
        if(count(post)>=post.getCapacity())throw error(409,"정원이 마감되었습니다.");
        assertSchedule(user,post);
        return dto(applications.save(new Application(post,user)));
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse update(Long id,Application.Status next,User viewer) {
        Application initial=applications.findById(id).orElseThrow(()->error(404,"신청을 찾을 수 없습니다."));
        Long applicantId=initial.getApplicant().getId(),postId=initial.getPost().getId();
        User applicant=lockUser(applicantId);Post post=lockPost(postId);
        Application a=applications.findById(id).orElseThrow();
        // Entity may have been read before waiting for the lock: refresh its status.
        entityManager.refresh(a);
        boolean owner=post.getAuthor().getId().equals(viewer.getId());
        if(next==CANCELLED) {
            if(!applicantId.equals(viewer.getId()))throw error(403,"본인의 신청만 취소할 수 있습니다.");
            if(a.getStatus()!=PENDING&&a.getStatus()!=ACCEPTED)throw error(409,"취소할 수 없는 신청 상태입니다.");
            assertNotStarted(post);
        } else {
            if(!owner)throw error(403,"개설자만 신청을 처리할 수 있습니다.");
            if((next!=ACCEPTED&&next!=REJECTED)||a.getStatus()!=PENDING)throw error(409,"대기 중인 신청만 수락·거절할 수 있습니다.");
            assertNotStarted(post);
            if(next==ACCEPTED) {
                if(count(post)>=post.getCapacity())throw error(409,"정원이 마감되었습니다.");
                assertSchedule(applicant,post);
            }
        }
        a.change(next);
        if(next==ACCEPTED || next==CANCELLED) {
            entityManager.flush();
            roles.updateOnMembershipChange(post);
        }
        return dto(a);
    }
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;
    public List<ApplicationResponse> mine(User user) {return applications.findByApplicantIdOrderByIdDesc(user.getId()).stream().map(this::dto).toList();}
    public List<ApplicationResponse> applicants(Long postId,User viewer) {
        Post p=requirePost(postId);if(!p.getAuthor().getId().equals(viewer.getId()))throw error(403,"개설자만 신청 목록을 볼 수 있습니다.");
        return applications.findByPostIdOrderByIdDesc(postId).stream().map(this::dto).toList();
    }
    public List<PostResponse> myStudies(User user) {
        var accepted=applications.findByApplicantIdOrderByIdDesc(user.getId()).stream().filter(a->a.getStatus()==ACCEPTED).map(a->a.getPost().getId()).collect(java.util.stream.Collectors.toSet());
        return posts.findAll(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,"id")).stream()
            .filter(p->p.isStudy()&&(p.getAuthor().getId().equals(user.getId())||accepted.contains(p.getId())))
            .map(p->response(p,user)).toList();
    }
}
