package com.bertansezgin.puzzle.player;

import java.time.Duration;
import java.time.Instant;

/**
 * Life regeneration, computed on demand from the stored count and the time it was stored.
 * No scheduled job refills lives: the count a player sees is always derived from server time,
 * so changing the phone's clock has no effect.
 */
public record Lives(int max, Duration regen) {

    /** Lives available at {@code now}. */
    public int current(int stored, Instant storedAt, Instant now) {
        if (stored >= max) {
            return max;
        }
        long gained = regenerated(storedAt, now);
        return (int) Math.min(max, stored + gained);
    }

    /** When the next life arrives, or null if the player is full. */
    public Instant nextLifeAt(int stored, Instant storedAt, Instant now) {
        if (current(stored, storedAt, now) >= max) {
            return null;
        }
        return storedAt.plus(regen.multipliedBy(regenerated(storedAt, now) + 1));
    }

    /** New stored state after taking one life; caller has checked that a life is available. */
    public State take(int stored, Instant storedAt, Instant now) {
        int current = current(stored, storedAt, now);
        if (current <= 0) {
            throw new IllegalStateException("no lives");
        }
        if (current >= max) {
            // Regeneration starts from the moment the first life is used.
            return new State(max - 1, now);
        }
        return new State(current - 1, carryOver(storedAt, now));
    }

    /** New stored state after giving one life back. */
    public State giveBack(int stored, Instant storedAt, Instant now) {
        int current = current(stored, storedAt, now);
        if (current + 1 >= max) {
            return new State(max, now);
        }
        return new State(current + 1, carryOver(storedAt, now));
    }

    private long regenerated(Instant storedAt, Instant now) {
        if (now.isBefore(storedAt)) {
            return 0;
        }
        return Duration.between(storedAt, now).dividedBy(regen);
    }

    /** Keeps the time already spent towards the next life instead of resetting it. */
    private Instant carryOver(Instant storedAt, Instant now) {
        return storedAt.plus(regen.multipliedBy(regenerated(storedAt, now)));
    }

    public record State(int stored, Instant storedAt) {
    }
}
