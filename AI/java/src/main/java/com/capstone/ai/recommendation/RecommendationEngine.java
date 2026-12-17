package com.capstone.ai.recommendation;

import com.capstone.ai.assessment.Stage;
import java.util.*;
import java.util.stream.Collectors;

/** Pure recommendation ranking. Stage ordinal + 1 equals concepts.json order. */
public final class RecommendationEngine {
    private RecommendationEngine() {}
    public record Member(long userId, Stage stage, double observedPL, long changes) {
        public Member {
            if (userId <= 0 || stage == null || !Double.isFinite(observedPL)
                    || observedPL < 0 || observedPL > 1 || changes < 0)
                throw new IllegalArgumentException("invalid member state");
        }
    }
    public record Group(long postId, List<Member> members) {
        public Group {
            if (postId <= 0 || members == null || members.isEmpty())
                throw new IllegalArgumentException("group must have members");
            members = List.copyOf(members);
            if (members.stream().map(Member::userId).distinct().count() != members.size())
                throw new IllegalArgumentException("duplicate members");
        }
    }
    public enum Kind { LEVEL, MENTOR, TOPIC }
    public record Ranked(long postId, double metric, Set<Stage> modalStages) {}

    public static List<Stage> stagePriority(Stage viewer) {
        Objects.requireNonNull(viewer);
        List<Stage> order = new ArrayList<>();
        order.add(viewer);
        for (int i=viewer.ordinal()-1; i>=0; --i) order.add(Stage.values()[i]);
        for (int i=viewer.ordinal()+1; i<Stage.values().length; ++i) order.add(Stage.values()[i]);
        return List.copyOf(order);
    }
    /** No arbitrary tie-break: return all equally modal stages. */
    public static Set<Stage> modalStages(Group group) {
        Map<Stage,Long> counts = group.members().stream()
            .collect(Collectors.groupingBy(Member::stage, () -> new EnumMap<>(Stage.class), Collectors.counting()));
        long max = Collections.max(counts.values());
        Set<Stage> result = EnumSet.noneOf(Stage.class);
        counts.forEach((stage,count) -> { if (count == max) result.add(stage); });
        return Set.copyOf(result);
    }
    public static double meanPL(Group group) {
        return group.members().stream().mapToDouble(Member::observedPL).average().orElseThrow();
    }
    public static double maxPL(Group group) {
        return group.members().stream().mapToDouble(Member::observedPL).max().orElseThrow();
    }
    public static long totalChanges(Group group) {
        return group.members().stream().mapToLong(Member::changes).sum();
    }
    public static Set<Long> mentorCandidates(Group group) {
        double max = maxPL(group);
        return group.members().stream().filter(m -> Double.compare(m.observedPL(),max) == 0)
            .map(Member::userId).collect(Collectors.toUnmodifiableSet());
    }
    public static List<Ranked> rank(Stage viewerStage, double viewerPL, List<Group> groups, Kind kind) {
        Objects.requireNonNull(viewerStage); Objects.requireNonNull(groups); Objects.requireNonNull(kind);
        if (!Double.isFinite(viewerPL) || viewerPL < 0 || viewerPL > 1)
            throw new IllegalArgumentException("invalid viewer P(L)");
        List<Stage> priority = stagePriority(viewerStage);
        List<Ranked> result = new ArrayList<>();
        for (Group g : groups) {
            double metric = switch (kind) {
                case LEVEL -> Math.abs(viewerPL - meanPL(g));
                case MENTOR -> maxPL(g);
                case TOPIC -> totalChanges(g);
            };
            result.add(new Ranked(g.postId(), metric, modalStages(g)));
        }
        Comparator<Ranked> metricSort = Comparator.comparingDouble(Ranked::metric);
        if (kind != Kind.LEVEL) metricSort = metricSort.reversed();
        result.sort(Comparator
            .comparingInt((Ranked r) -> r.modalStages().stream()
                .mapToInt(priority::indexOf).min().orElseThrow())
            .thenComparing(metricSort)
            .thenComparingLong(Ranked::postId));
        return List.copyOf(result);
    }
    /** Only finalized BKT observations count; NEEDS_REVIEW does not. */
    public static int changeIncrement(double previous, double current, boolean finalized) {
        if (!finalized) return 0;
        if (!Double.isFinite(previous) || !Double.isFinite(current)
                || previous < 0 || previous > 1 || current < 0 || current > 1)
            throw new IllegalArgumentException("invalid P(L)");
        return Double.compare(previous,current) == 0 ? 0 : 1;
    }
}
