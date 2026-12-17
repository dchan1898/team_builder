package com.capstone.ai.bkt;

import com.capstone.ai.assessment.Difficulty;
import com.capstone.ai.assessment.DifficultyEngine.Direction;
import java.util.Collections;
import java.util.List;
import com.capstone.ai.assessment.QuestionType;
import com.capstone.ai.assessment.Stage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BktCalculatorTest {
    private final BktParameters params = BktParameters.forVersion("2.3.0");

    @Test void defaultsAndGuessByQuestionType() {
        assertEquals(0.300, params.pL0(), 1e-12);
        assertEquals(0.100, params.basePT(), 1e-12);
        assertEquals(0.100, params.pS(), 1e-12);
        assertEquals(0.333, params.guess(QuestionType.MULTIPLE_CHOICE, 3), 1e-12);
        assertEquals(0.200, params.guess(QuestionType.MULTIPLE_CHOICE, 5), 1e-12);
        assertEquals(0.100, params.guess(QuestionType.SHORT_ANSWER, 0), 1e-12);
        assertEquals(2, QuestionType.values().length);
        assertArrayEquals(
            new QuestionType[]{QuestionType.MULTIPLE_CHOICE, QuestionType.SHORT_ANSWER},
            QuestionType.values());
    }

    @Test void posteriorForCorrectAnswerIsNotImmediatelyTransitioned() {
        double result = BktCalculator.observe(0.3, true, params,
            QuestionType.MULTIPLE_CHOICE, 5);
        assertEquals(0.27 / (0.27 + 0.7 * 0.2), result, 1e-12);
    }

    @Test void posteriorForIncorrectAnswer() {
        double result = BktCalculator.observe(0.3, false, params,
            QuestionType.MULTIPLE_CHOICE, 5);
        assertEquals(0.03 / (0.03 + 0.7 * 0.8), result, 1e-12);
    }

    @Test void transitionIsSeparateFromObservation() {
        double first = BktCalculator.observe(0.3, true, params, QuestionType.SHORT_ANSWER, 0);
        double second = BktCalculator.observe(first, false, params, QuestionType.SHORT_ANSWER, 0);
        assertEquals(second + (1 - second) * 0.1,
            BktCalculator.transition(second, 0.1), 1e-12);
    }

    @Test void transferMultiplierAtStreakBoundaries() {
        assertEquals(0.100, params.transition(Direction.UP, 1), 1e-12);
        assertEquals(0.115, params.transition(Direction.UP, 2), 1e-12);
        assertEquals(0.130, params.transition(Direction.UP, 3), 1e-12);
        assertEquals(0.140, params.transition(Direction.UP, 4), 1e-12);
        assertEquals(0.150, params.transition(Direction.UP, 5), 1e-12);
        assertEquals(0.150, params.transition(Direction.UP, 10), 1e-12);
        assertEquals(0.085, params.transition(Direction.DOWN, 2), 1e-12);
        assertEquals(0.070, params.transition(Direction.DOWN, 3), 1e-12);
        assertEquals(0.060, params.transition(Direction.DOWN, 4), 1e-12);
        assertEquals(0.050, params.transition(Direction.DOWN, 5), 1e-12);
        assertEquals(0.100, params.transition(Direction.HOLD, 0), 1e-12);
    }

    @Test void fixedPlanStreakFactorsCorrectAndIncorrect() {
        assertEquals("2.3.0", params.version());
        assertEquals(0.100, params.transitionForAnswerStreak(true, 1), 1e-12);
        assertEquals(0.110, params.transitionForAnswerStreak(true, 2), 1e-12);
        assertEquals(0.115, params.transitionForAnswerStreak(true, 3), 1e-12);
        assertEquals(0.120, params.transitionForAnswerStreak(true, 4), 1e-12);
        assertEquals(0.120, params.transitionForAnswerStreak(true, 9), 1e-12);
        assertEquals(0.100, params.transitionForAnswerStreak(false, 1), 1e-12);
        assertEquals(0.090, params.transitionForAnswerStreak(false, 2), 1e-12);
        assertEquals(0.085, params.transitionForAnswerStreak(false, 3), 1e-12);
        assertEquals(0.080, params.transitionForAnswerStreak(false, 4), 1e-12);
        assertEquals(0.080, params.transitionForAnswerStreak(false, 12), 1e-12);
        assertThrows(IllegalArgumentException.class,
            () -> params.transitionForAnswerStreak(true, 0));
    }

    @Test void signedTransferAtEveryStreakBoundary() {
        var current = BktParameters.forVersion("2.5.0");
        assertEquals("2.5.0", current.version());
        assertEquals(.300, current.pL0(), 1e-12);
        assertEquals(0, current.basePT(), 1e-12);
        assertEquals(.100, current.pS(), 1e-12);
        assertEquals(.333, current.guess(QuestionType.MULTIPLE_CHOICE, 3), 1e-12);
        assertEquals(.200, current.guess(QuestionType.MULTIPLE_CHOICE, 5), 1e-12);
        assertEquals(.100, current.guess(QuestionType.SHORT_ANSWER, 0), 1e-12);
        double[] level = {0, 0, .010, .020, .030, .040, .040};
        for (int i = 0; i < level.length; i++) {
            assertEquals(level[i], current.transition(Direction.UP, i), 1e-12);
            assertEquals(-level[i], current.transition(Direction.DOWN, i), 1e-12);
            assertEquals(0, current.transition(Direction.HOLD, i), 1e-12);
        }
        assertEquals(.040, current.transition(Direction.UP, 100), 1e-12);
        assertEquals(-.040, current.transition(Direction.DOWN, 100), 1e-12);
        double[] fixed = {0, 0, .015, .025, .040, .040};
        for (int i = 1; i < fixed.length; i++) {
            assertEquals(fixed[i], current.transitionForAnswerStreak(true, i), 1e-12);
            assertEquals(-fixed[i], current.transitionForAnswerStreak(false, i), 1e-12);
        }
        assertEquals(.040, current.transitionForAnswerStreak(true, 100), 1e-12);
        assertEquals(-.040, current.transitionForAnswerStreak(false, 100), 1e-12);
    }

    @Test void posteriorDependentScalingAndSignedTransition() {
        var current = BktParameters.forVersion("2.4.0");
        double[] probabilities = {0, .2, .5, .8, 1};
        double[] positive = {.08, .064, .04, .016, 0};
        double[] negative = {0, -.016, -.04, -.064, -.08};
        double[] nextUp = {.08, .2512, .52, .8032, 1};
        double[] nextDown = {0, .1968, .48, .7488, .92};
        for (int i = 0; i < probabilities.length; i++) {
            double p = probabilities[i];
            double up = BktCalculator.adjustedPT(p, .040, current);
            double down = BktCalculator.adjustedPT(p, -.040, current);
            assertEquals(positive[i], up, 1e-12);
            assertEquals(negative[i], down, 1e-12);
            assertEquals(nextUp[i], BktCalculator.transition(p, up), 1e-12);
            assertEquals(nextDown[i], BktCalculator.transition(p, down), 1e-12);
            assertEquals(p, BktCalculator.transition(p, BktCalculator.adjustedPT(p, 0, current)), 1e-12);
        }
        for (int i = 0; i <= 1000; i++) {
            double p = i / 1000.0;
            double up = BktCalculator.transition(p, BktCalculator.adjustedPT(p, .040, current));
            double down = BktCalculator.transition(p, BktCalculator.adjustedPT(p, -.040, current));
            assertTrue(p <= up && up <= 1);
            assertTrue(0 <= down && down <= p);
        }
        assertThrows(IllegalArgumentException.class, () -> BktCalculator.transition(.5, -1.01));
        assertThrows(IllegalArgumentException.class, () -> BktCalculator.adjustedPT(.5, Double.NaN, current));
        assertEquals(.115, BktCalculator.adjustedPT(.9, .115, params), 1e-12);
        assertEquals(.9115, BktCalculator.transition(.9, .115), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> BktParameters.forVersion("unknown"));
    }

    @Test void weightedObservationUsesPriorAndUnscaledSignedTransfer() {
        var current = BktParameters.forVersion("2.5.0");
        var previous = BktParameters.forVersion("2.4.0");
        for (var type : QuestionType.values()) {
            for (int count : type == QuestionType.SHORT_ANSWER ? new int[]{0} : new int[]{3, 5}) {
                for (int i = 0; i <= 1000; i++) {
                    double p = i / 1000.0;
                    double g = current.guess(type, count);
                    double c = p * .9 / (p * .9 + (1-p) * g);
                    double w = p * .1 / (p * .1 + (1-p) * (1-g));
                    double up = BktCalculator.observe(p, true, current, type, count);
                    double down = BktCalculator.observe(p, false, current, type, count);
                    assertEquals(p + .1 * (2-p) * (c-p), up, 1e-12);
                    assertEquals(p + .1 * (2-p) * (w-p), down, 1e-12);
                    assertTrue(up + 1e-12 >= p && up <= 1);
                    assertTrue(down <= p + 1e-12 && down >= 0);
                    assertEquals(c, BktCalculator.observe(p, true, previous, type, count), 1e-12);
                    assertEquals(.04, BktCalculator.adjustedPT(p, .04, current), 1e-12);
                    assertEquals(-.04, BktCalculator.adjustedPT(p, -.04, current), 1e-12);
                    assertEquals(p + (1-p)*.04, BktCalculator.transition(p, .04), 1e-12);
                    assertEquals(p - p*.04, BktCalculator.transition(p, -.04), 1e-12);
                }
            }
        }
        assertEquals(.384, BktCalculator.observe(.3, true, current, QuestionType.SHORT_ANSWER, 0), 1e-12);
        assertEquals(.96, BktCalculator.transition(1, -.04), 1e-12);
        assertEquals(.04, BktCalculator.transition(0, .04), 1e-12);
    }

    @Test void unifiedStreakWeightsAndSignedTransferAcrossAllEvaluationTypes() {
        var current = BktParameters.forVersion("2.7.0");
        assertEquals("2.7.0", current.version());
        assertTrue(current.unifiedAnswerStreak());
        assertFalse(BktParameters.forVersion("2.6.0").unifiedAnswerStreak());
        double[] weights = {.100, .117, .133, .150, .150};
        double[] transfers = {0, .013, .027, .040, .040};
        for (int streak = 1; streak <= weights.length; streak++) {
            double weight = weights[streak - 1], t = transfers[streak - 1];
            assertEquals(t, current.transition(Direction.UP, streak), 1e-12);
            assertEquals(-t, current.transition(Direction.DOWN, streak), 1e-12);
            assertEquals(0, current.transition(Direction.HOLD, streak), 1e-12);
            assertEquals(t, current.transitionForAnswerStreak(true, streak), 1e-12);
            assertEquals(-t, current.transitionForAnswerStreak(false, streak), 1e-12);
            for (double p : new double[]{0, .1, .3, .5, .9, 1}) {
                assertEquals(weight, current.observationWeight(p, streak), 1e-12);
                for (var type : QuestionType.values()) {
                    for (int count : type == QuestionType.SHORT_ANSWER ? new int[]{0} : new int[]{3, 5}) {
                        double g = current.guess(type, count);
                        for (boolean correct : new boolean[]{true, false}) {
                            double a = p * (correct ? .9 : .1);
                            double raw = a / (a + (1-p) * (correct ? g : 1-g));
                            double observed = BktCalculator.observe(p, correct, current, type, count, streak);
                            assertEquals(p + weight * (raw-p), observed, 1e-12);
                            assertTrue(observed >= 0 && observed <= 1);
                            assertTrue(correct ? observed + 1e-12 >= p : observed <= p + 1e-12);
                        }
                    }
                }
                assertEquals(t, BktCalculator.adjustedPT(p, t, current), 1e-12);
                assertEquals(-t, BktCalculator.adjustedPT(p, -t, current), 1e-12);
            }
        }
        assertEquals(.150, current.observationWeight(.9, 100), 1e-12);
        assertEquals(.040, current.transition(Direction.UP, 100), 1e-12);
        assertEquals(-.040, current.transitionForAnswerStreak(false, 100), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> current.observationWeight(.5, 0));
        assertEquals(.1 * (2-.3), BktParameters.forVersion("2.5.0").observationWeight(.3, 4), 1e-12);
    }

    @Test void difficultyWeightedTransferUsesEveryTableEntryAndMixedCounts() {
        var current = BktParameters.forVersion("2.8.0");
        assertEquals("2.8.0", current.version());
        assertTrue(current.difficultyWeightedPT());
        assertFalse(BktParameters.forVersion("2.7.0").difficultyWeightedPT());
        double[][] up = {{.010,.020,.030}, {.013,.027,.040}, {.015,.030,.045}, {.017,.033,.050}};
        double[][] down = {{-.017,-.033,-.050}, {-.015,-.030,-.045}, {-.013,-.027,-.040}, {-.010,-.020,-.030}};
        for (Difficulty difficulty : Difficulty.values()) {
            for (int count : new int[]{1,2,3,4,5,12}) {
                var streak = Collections.nCopies(count, difficulty);
                int column = Math.min(count,4)-2;
                assertEquals(count == 1 ? 0 : up[difficulty.ordinal()][column],
                    current.transitionForAnswerStreak(true, streak), 1e-12);
                assertEquals(count == 1 ? 0 : down[difficulty.ordinal()][column],
                    current.transitionForAnswerStreak(false, streak), 1e-12);
            }
        }
        var mixed = List.of(Difficulty.EASY, Difficulty.EASY, Difficulty.MEDIUM);
        assertEquals((2*.010+.013)/3, current.transitionForAnswerStreak(true, mixed), 1e-12);
        assertEquals((-2*.017-.015)/3, current.transitionForAnswerStreak(false, mixed), 1e-12);
        assertEquals((.010+.013)/2, current.transitionForAnswerStreak(true,
            List.of(Difficulty.EASY, Difficulty.MEDIUM)), 1e-12);
        assertEquals((2*.010+.013)/3, current.transitionForAnswerStreak(true,
            List.of(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.EASY)), 1e-12);
        var four = List.of(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD, Difficulty.VERY_HARD);
        assertEquals((.010+.013+.015+.017)/4, current.transitionForAnswerStreak(true, four), 1e-12);
        assertEquals((-.017-.015-.013-.010)/4, current.transitionForAnswerStreak(false, four), 1e-12);
        var longer = List.of(Difficulty.EASY, Difficulty.EASY, Difficulty.EASY, Difficulty.EASY,
            Difficulty.MEDIUM, Difficulty.MEDIUM, Difficulty.HARD);
        assertEquals((4*.030+2*.013+.015)/7, current.transitionForAnswerStreak(true, longer), 1e-12);
        assertEquals((-4*.050-2*.015-.013)/7, current.transitionForAnswerStreak(false, longer), 1e-12);
        assertEquals(.027, BktParameters.forVersion("2.7.0").transitionForAnswerStreak(true, mixed), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> current.transitionForAnswerStreak(true, List.of()));
        assertThrows(IllegalArgumentException.class, () -> current.transitionForAnswerStreak(true, 2));
        assertEquals(.133, current.observationWeight(.9, 3), 1e-12);
    }

    @Test void halfSingleOccurrencePTPreservesSignsAndActualWeights() {
        var current = BktParameters.defaults();
        var previous = BktParameters.forVersion("2.8.0");
        assertEquals("2.9.0", current.version());
        assertTrue(current.halfSingleOccurrencePT());
        assertFalse(previous.halfSingleOccurrencePT());
        double[][] up = {{.010,.020,.030}, {.013,.027,.040}, {.015,.030,.045}, {.017,.033,.050}};
        double[][] down = {{-.017,-.033,-.050}, {-.015,-.030,-.045}, {-.013,-.027,-.040}, {-.010,-.020,-.030}};
        for (boolean correct : new boolean[]{true,false}) {
            double[][] table = correct ? up : down;
            for (Difficulty a : Difficulty.values()) {
                for (int count : new int[]{1,2,3,4,5,12}) {
                    var same = Collections.nCopies(count, a);
                    double expected = count == 1 ? 0 : table[a.ordinal()][Math.min(count,4)-2];
                    assertEquals(expected, current.transitionForAnswerStreak(correct, same), 1e-12);
                    assertEquals(previous.transitionForAnswerStreak(correct, same),
                        current.transitionForAnswerStreak(correct, same), 1e-12);
                }
                for (Difficulty b : Difficulty.values()) {
                    if (a == b) continue;
                    double tA = table[a.ordinal()][0], tB = table[b.ordinal()][0];
                    assertEquals((tA/2+tB/2)/2, current.transitionForAnswerStreak(correct, List.of(a,b)), 1e-12);
                    assertEquals((2*tA+tB/2)/3, current.transitionForAnswerStreak(correct, List.of(a,a,b)), 1e-12);
                    assertEquals((2*tA+tB/2)/3, current.transitionForAnswerStreak(correct, List.of(a,b,a)), 1e-12);
                    assertEquals((2*tA+2*tB)/4, current.transitionForAnswerStreak(correct, List.of(a,b,a,b)), 1e-12);
                }
            }
            var all = List.of(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD, Difficulty.VERY_HARD);
            double expected = (table[0][0]+table[1][0]+table[2][0]+table[3][0])/8;
            assertEquals(expected, current.transitionForAnswerStreak(correct, all), 1e-12);
            var longer = List.of(Difficulty.EASY, Difficulty.EASY, Difficulty.EASY, Difficulty.EASY,
                Difficulty.MEDIUM, Difficulty.MEDIUM, Difficulty.HARD);
            assertEquals((4*table[0][2]+2*table[1][0]+table[2][0]/2)/7,
                current.transitionForAnswerStreak(correct, longer), 1e-12);
        }
        var mixed = List.of(Difficulty.EASY, Difficulty.EASY, Difficulty.MEDIUM);
        assertEquals(.011, previous.transitionForAnswerStreak(true, mixed), 1e-12);
        assertEquals((2*.010+.0065)/3, current.transitionForAnswerStreak(true, mixed), 1e-12);
        assertEquals((-2*.017-.0075)/3, current.transitionForAnswerStreak(false, mixed), 1e-12);
        assertEquals(.133, current.observationWeight(.9, 3), 1e-12);
    }

    @Test void categoryThresholds() {
        assertEquals("하수", BktCalculator.category(0.3999));
        assertEquals("중수", BktCalculator.category(0.4));
        assertEquals("중수", BktCalculator.category(0.5999));
        assertEquals("고수", BktCalculator.category(0.6));
    }

    @Test void invalidProbabilitiesAndChoiceCounts() {
        assertThrows(IllegalArgumentException.class,
            () -> BktCalculator.observe(-1, true, params, QuestionType.SHORT_ANSWER, 0));
        assertThrows(IllegalArgumentException.class,
            () -> params.guess(QuestionType.MULTIPLE_CHOICE, 4));
        assertThrows(IllegalArgumentException.class,
            () -> params.guess(QuestionType.SHORT_ANSWER, 3));
        assertThrows(IllegalArgumentException.class,
            () -> params.guess(null, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new BktParameters(0.3005, 0.1, 0.1, 0.1, "2.0.0"));
    }

    @Test void impossibleObservationRejected() {
        BktParameters p = new BktParameters(0, 0, 0, 0, "2.0.0");
        assertThrows(IllegalArgumentException.class,
            () -> BktCalculator.observe(0, true, p, QuestionType.SHORT_ANSWER, 0));
    }

    @Test void initialStageKnowledgeIsStageSpecific() {
        StageKnowledgeState state = StageKnowledgeState.initial(Stage.BASIC, params);
        assertEquals(Stage.BASIC, state.stage());
        assertEquals(0.3, state.observedPosterior(), 1e-12);
        assertEquals(0.3, state.nextQuestionPrior(), 1e-12);
    }
}
