package com.capstone.backend.study;

import com.capstone.ai.recommendation.RecommendationEngine;
import com.capstone.backend.post.Post;
import com.capstone.backend.post.StudyMode;
import com.capstone.backend.recommendation.RecommendationService;
import com.capstone.backend.user.UserRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** General studies only suggest; mentor-mentee studies assign on confirmed membership changes.
 * Tied mentor maxima or missing evidence are not assigned arbitrarily.
 */
@Service
public class StudyRoleAssignmentService {
    private final StudyRoleAssignmentRepository assignments;
    private final RecommendationService recommendations;
    private final UserRepository users;
    public StudyRoleAssignmentService(StudyRoleAssignmentRepository assignments,
                                      RecommendationService recommendations,
                                      UserRepository users) {
        this.assignments=assignments; this.recommendations=recommendations; this.users=users;
    }
    @Transactional
    public void updateOnMembershipChange(Post post) {
        if(post.getStudyMode()!=StudyMode.MENTOR_MENTEE)return;
        Optional<RecommendationEngine.Group> group=recommendations.group(post);
        if(group.isEmpty())return; // Do not silently overwrite an earlier assignment without complete data.
        Set<Long> candidateIds=RecommendationEngine.mentorCandidates(group.get());
        if(candidateIds.size()!=1)return; // No arbitrary tie-breaking.
        Long mentorId=candidateIds.iterator().next();
        assignments.deleteForPost(post.getId());
        List<StudyRoleAssignment> newAssignments=new ArrayList<>();
        for(var member:group.get().members()) {
            var user=users.findById(member.userId()).orElseThrow();
            newAssignments.add(new StudyRoleAssignment(post,user,
                member.userId()==mentorId?StudyRoleAssignment.Role.MENTOR
                                         :StudyRoleAssignment.Role.MENTEE));
        }
        assignments.saveAll(newAssignments);
    }
    @Transactional(readOnly=true)
    public Set<Long> candidates(Post post) {
        return recommendations.group(post)
            .map(RecommendationEngine::mentorCandidates).orElse(Set.of());
    }
    @Transactional(readOnly=true)
    public Map<Long,String> roles(Post post) {
        if(post.getStudyMode()!=StudyMode.MENTOR_MENTEE)return Map.of();
        Map<Long,String> result=new LinkedHashMap<>();
        for(var r:assignments.findByPostId(post.getId()))
            result.put(r.getUserId(),r.getRole().name());
        return Map.copyOf(result);
    }
}
