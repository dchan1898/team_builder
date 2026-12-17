package com.capstone.ai.assessment;

public enum Difficulty {
    EASY, MEDIUM, HARD, VERY_HARD;

    public Difficulty up() {
        return values()[Math.min(ordinal() + 1, values().length - 1)];
    }

    public Difficulty down() {
        return values()[Math.max(ordinal() - 1, 0)];
    }
}
