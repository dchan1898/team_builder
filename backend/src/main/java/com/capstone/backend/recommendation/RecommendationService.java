package com.capstone.backend.recommendation;

import com.capstone.ai.assessment.Stage;
import com.capstone.ai.recommendation.RecommendationEngine;
import com.capstone.backend.learning.LearningStateService;
import com.capstone.backend.learning.LiveAssessmentService;
import com.capstone.backend.learning.UserStageState;
import com.capstone.backend.post.Post;
import com.capstone.backend.post.PostRepository;
import com.capstone.backend.study.Application;
import com.capstone.backend.study.ApplicationRepository;
import com.capstone.backend.user.User;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

/** Reads real author/ACCEPTED membership. No mock P(L) or inferred stage. */
@Service
@Transactional(readOnly=true)
public class RecommendationService {
    private final PostRepository posts;
    private final ApplicationRepository applications;
    private final LearningStateService learning;
    private final LiveAssessmentService assessments;
    public RecommendationService(PostRepository posts,ApplicationRepository applications,
                                 LearningStateService learning,LiveAssessmentService assessments) {
        this.posts=posts; this.applications=applications; this.learning=learning; this.assessments=assessments;
    }
    public Optional<RecommendationEngine.Group> group(Post post) {
        return group(post,null);
    }
    private Optional<RecommendationEngine.Group> group(Post post, Stage basis) {
        if (!post.isStudy() || !"파이썬 기초".equals(post.getTopic()))
            return Optional.empty();
        LinkedHashMap<Long,User> members=new LinkedHashMap<>();
        members.put(post.getAuthor().getId(),post.getAuthor());
        for (Application a:applications.findByPostIdOrderByIdDesc(post.getId()))
            if (a.getStatus()==Application.Status.ACCEPTED)
                members.put(a.getApplicant().getId(),a.getApplicant());
        List<RecommendationEngine.Member> items=new ArrayList<>();
        for (User user:members.values()) {
            Optional<UserStageState> state=learning.current(user);
            // Never pretend a group average or mentor ranking is known if data is missing.
            if(state.isEmpty())return Optional.empty();
            UserStageState s=state.get();
            var measured=basis==null || basis.ordinal()+1==s.getStageOrder()
                ? state : learning.atStage(user,basis.ordinal()+1);
            // Compare the same stage for every confirmed member. Never invent missing P(L).
            if(measured.isEmpty())return Optional.empty();
            items.add(new RecommendationEngine.Member(user.getId(),
                Stage.values()[s.getStageOrder()-1],measured.get().getObservedPosterior(),learning.totalChanges(user)));
        }
        return Optional.of(new RecommendationEngine.Group(post.getId(),items));
    }
    public RecommendationResponse forViewer(User viewer,Stage requested) {
        OffsetDateTime now=OffsetDateTime.now();
        List<Stage> unlocked=assessments.catalog(viewer.getId()).stream()
            .filter(LiveAssessmentService.StageAccess::levelUnlocked)
            .map(a->Stage.valueOf(a.stageId())).toList();
        Stage basis=requested==null ? unlocked.get(unlocked.size()-1) : requested;
        if(!unlocked.contains(basis))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Not an unlocked learning stage");
        Optional<UserStageState> state=learning.atStage(viewer,basis.ordinal()+1);
        if(state.isEmpty()) {
            var missing=new RecommendationResponse.Section("UNAVAILABLE",
                List.of("LEVEL_EVIDENCE_INSUFFICIENT"),List.of());
            return new RecommendationResponse(missing,missing,missing,"recommendation-v1",now,basis,unlocked);
        }
        UserStageState me=state.get();
        Map<Long,Post> available=new LinkedHashMap<>();
        List<RecommendationEngine.Group> groups=new ArrayList<>();
        List<RecommendationEngine.Group> comparableGroups=new ArrayList<>();
        for(Post post:posts.findAll()) {
            if (!post.isStudy() || !"파이썬 기초".equals(post.getTopic())
                || post.hasStarted())continue;
            available.put(post.getId(),post);
            group(post).ifPresent(groups::add);
            group(post,basis).ifPresent(comparableGroups::add);
        }
        return new RecommendationResponse(
            section(basis,me.getObservedPosterior(),comparableGroups,available,RecommendationEngine.Kind.LEVEL),
            section(basis,me.getObservedPosterior(),comparableGroups,available,RecommendationEngine.Kind.MENTOR),
            section(basis,me.getObservedPosterior(),groups,available,RecommendationEngine.Kind.TOPIC),
            "recommendation-v1",now,basis,unlocked);
    }
    private RecommendationResponse.Section section(Stage stage,double pl,
         List<RecommendationEngine.Group> groups,Map<Long,Post> posts,RecommendationEngine.Kind kind) {
        if(posts.isEmpty())
            return new RecommendationResponse.Section("AVAILABLE",List.of(),List.of());
        if(groups.isEmpty()) {
            return new RecommendationResponse.Section("UNAVAILABLE",
                List.of("LEVEL_EVIDENCE_INSUFFICIENT"),List.of());
        }
        Map<Long,RecommendationEngine.Group> byId=groups.stream()
            .collect(Collectors.toMap(RecommendationEngine.Group::postId,g->g));
        List<RecommendationResponse.Item> items=new ArrayList<>();
        for(var r:RecommendationEngine.rank(stage,pl,groups,kind)) {
            var post=posts.get(r.postId());
            var group=byId.get(r.postId());
            String reason=switch(kind) {
                case LEVEL -> {
                    double difference=RecommendationEngine.meanPL(group)-pl;
                    yield "평균 P(L) 차이: " + String.format(Locale.ROOT,"%s %.2f",
                        difference < 0 ? "-" : "+",Math.abs(difference));
                }
                case MENTOR -> "최고 P(L): " + String.format(Locale.ROOT,"%.2f",r.metric());
                case TOPIC -> "총 P(L) 변화 횟수: " + (long)r.metric();
            };
            String code=switch(kind) {
                case LEVEL -> "SIMILAR_LEVEL";
                case MENTOR -> "HIGHEST_PL_MENTOR";
                case TOPIC -> "PL_CHANGE_ACTIVITY";
            };
            Set<Long> mentorCandidates=kind==RecommendationEngine.Kind.MENTOR
                ? RecommendationEngine.mentorCandidates(group):Set.of();
            items.add(new RecommendationResponse.Item(r.postId(),post.getTitle(),reason,
                List.of(code),mentorCandidates));
        }
        return new RecommendationResponse.Section("AVAILABLE",List.of(),List.copyOf(items));
    }
}
