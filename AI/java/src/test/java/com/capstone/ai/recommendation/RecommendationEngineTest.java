package com.capstone.ai.recommendation;

import com.capstone.ai.assessment.Stage;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecommendationEngineTest {
    private static RecommendationEngine.Member m(long id, Stage s, double p, long c) {
        return new RecommendationEngine.Member(id,s,p,c);
    }
    @Test void priorityFollowsOneToFourAndLowerThenHigher() {
        assertEquals(List.of(Stage.BEGINNER, Stage.BASIC, Stage.INTERMEDIATE, Stage.ADVANCED),
            RecommendationEngine.stagePriority(Stage.BEGINNER));
    }
    @Test void doesNotArbitrarilyResolveModalOrMentorTies() {
        var tie = new RecommendationEngine.Group(1,List.of(
            m(1,Stage.BASIC,.8,1),m(2,Stage.BEGINNER,.8,1)));
        assertEquals(Set.of(Stage.BASIC,Stage.BEGINNER),RecommendationEngine.modalStages(tie));
        assertEquals(Set.of(1L,2L),RecommendationEngine.mentorCandidates(tie));
    }
    @Test void independentlyRanksAllThreeModes() {
        var a = new RecommendationEngine.Group(1,List.of(
            m(1,Stage.BEGINNER,.4,1),m(2,Stage.BEGINNER,.5,1)));
        var b = new RecommendationEngine.Group(2,List.of(
            m(3,Stage.BEGINNER,.8,5),m(4,Stage.BEGINNER,.9,5)));
        assertEquals(1L,RecommendationEngine.rank(Stage.BEGINNER,.45,List.of(b,a),
            RecommendationEngine.Kind.LEVEL).get(0).postId());
        assertEquals(2L,RecommendationEngine.rank(Stage.BEGINNER,.45,List.of(a,b),
            RecommendationEngine.Kind.MENTOR).get(0).postId());
        assertEquals(2L,RecommendationEngine.rank(Stage.BEGINNER,.45,List.of(a,b),
            RecommendationEngine.Kind.TOPIC).get(0).postId());
    }
    @Test void changesOnlyWhenFinalizedValueDiffers() {
        assertEquals(1,RecommendationEngine.changeIncrement(.3,.4,true));
        assertEquals(0,RecommendationEngine.changeIncrement(.3,.3,true));
        assertEquals(0,RecommendationEngine.changeIncrement(.3,.4,false));
    }
}
