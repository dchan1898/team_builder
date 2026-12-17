package com.capstone.backend.learning;

import com.capstone.backend.user.User;
import com.capstone.backend.user.UserRepository;
import com.capstone.ai.recommendation.RecommendationEngine;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Called only by the trusted finalized assessment pipeline, never from user-entered P(L). */
@Service
public class LearningStateService {
    private final UserStageStateRepository states;
    private final LearningObservationRepository observations;
    private final UserRepository users;
    public LearningStateService(UserStageStateRepository states,LearningObservationRepository observations,
                                UserRepository users) {
        this.states=states; this.observations=observations; this.users=users;
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void recordFinalized(User user,int stage,String attemptKey,String questionId,
                                double previous,double current,double nextPrior,String parameterVersion) {
        if(user==null || stage<1 || stage>4 || attemptKey==null || attemptKey.isBlank()
           || questionId==null || questionId.isBlank() || parameterVersion==null
           || parameterVersion.isBlank() || !validPL(previous) || !validPL(current)
           || !validPL(nextPrior))
            throw new IllegalArgumentException("invalid trusted observation");
        users.lockById(user.getId()).orElseThrow();
        if(observations.existsByUserIdAndAttemptKeyAndQuestionId(user.getId(),attemptKey,questionId))
            return;
        boolean changed=RecommendationEngine.changeIncrement(previous,current,true)==1;
        UserStageState state=states.findByUserIdAndStageOrder(user.getId(),stage)
            .orElseGet(()->new UserStageState(user,stage,previous,previous,parameterVersion));
        state.record(current,nextPrior,parameterVersion,changed);
        states.save(state);
        observations.save(new LearningObservation(user,attemptKey,questionId,stage,
            previous,current,changed));
    }
    /** A seeded fixture entitlement is backed by the original, explicitly synthetic observations.
     * An ordinary signup or a user-supplied stage cannot grant this entitlement.
     */
    static int fixtureReachedStage(User user, LearningObservationRepository observations) {
        String email=user.getEmail();
        if (!email.matches("fixture-rec-v1-(viewer-(basic|beginner|intermediate|advanced)|g[0-9]{2}-m[0-9]{2})@example\\.invalid"))
            return 0;
        String key=email.substring("fixture-rec-v1-".length(), email.indexOf('@'));
        Integer stage=observations.fixtureReachedStage(user.getId(),"fixture-recommendation-v1:"+key);
        return stage!=null && stage>=1 && stage<=4 ? stage : 0;
    }
    @Transactional(readOnly=true)
    public int fixtureReachedStage(long userId) {
        return users.findById(userId).map(user->fixtureReachedStage(user,observations)).orElse(0);
    }
    @Transactional(readOnly=true)
    public Optional<UserStageState> atStage(User user,int stageOrder) {
        return states.findByUserIdAndStageOrder(user.getId(),stageOrder);
    }
    private static boolean validPL(double value) {
        return Double.isFinite(value) && value>=0 && value<=1;
    }
    @Transactional(readOnly=true)
    public long totalChanges(User user) {
        return states.findByUserId(user.getId()).stream()
            .mapToLong(UserStageState::getChangeCount).sum();
    }
    @Transactional(readOnly=true)
    public Optional<UserStageState> current(User user) {
        return states.findByUserId(user.getId()).stream()
            .max(java.util.Comparator.comparingInt(UserStageState::getStageOrder));
    }
}
