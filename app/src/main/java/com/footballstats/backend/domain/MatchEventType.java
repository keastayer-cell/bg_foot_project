package com.footballstats.backend.domain;

public enum MatchEventType {
    GOAL,
    OWN_GOAL,
    PENALTY_GOAL,
    MISSED_PENALTY,
    YELLOW_CARD,
    RED_CARD,
    SECOND_YELLOW_RED,
    SUBSTITUTION,
    START,
    END;

    // SECOND_YELLOW_RED represents the second caution itself and the resulting dismissal.
    public int cautions() {
        return this == YELLOW_CARD || this == SECOND_YELLOW_RED ? 1 : 0;
    }

    public int dismissals() {
        return this == RED_CARD || this == SECOND_YELLOW_RED ? 1 : 0;
    }
}
