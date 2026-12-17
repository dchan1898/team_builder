package com.capstone.ai.assessment;

/** Sequential learning stages. P(L) is tracked by stage, not by concept. */
public enum Stage {
    BASIC(Difficulty.EASY, Difficulty.MEDIUM),
    BEGINNER(Difficulty.EASY, Difficulty.HARD),
    INTERMEDIATE(Difficulty.EASY, Difficulty.VERY_HARD),
    ADVANCED(Difficulty.MEDIUM, Difficulty.VERY_HARD);

    private final Difficulty minimum;
    private final Difficulty maximum;

    Stage(Difficulty minimum, Difficulty maximum) {
        this.minimum = minimum;
        this.maximum = maximum;
    }

    public Difficulty startingDifficulty() { return minimum; }
    public Difficulty minimumDifficulty() { return minimum; }
    public Difficulty maximumDifficulty() { return maximum; }

    public boolean allows(Difficulty difficulty) {
        return difficulty != null && difficulty.ordinal() >= minimum.ordinal()
            && difficulty.ordinal() <= maximum.ordinal();
    }

    public Stage next() {
        if (this == ADVANCED) throw new IllegalStateException("ADVANCED is the final stage");
        return values()[ordinal() + 1];
    }
}
