package com.bertansezgin.puzzle.level;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Version;

/**
 * One play of one level. The server issues the id when the level starts; the result must come back
 * with that id, so a client cannot invent results, and sending the same result twice is harmless.
 */
@Entity
public class LevelAttempt {

    @Id
    private UUID id;
    private UUID playerId;
    private int level;

    @Enumerated(EnumType.STRING)
    private AttemptStatus status;

    private Instant startedAt;
    private Instant expiresAt;
    private Instant finishedAt;
    private Integer score;
    private Integer stars;
    private Long coinsAwarded;

    @Version
    private long version;

    protected LevelAttempt() {
    }

    public LevelAttempt(UUID playerId, int level, Instant now, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.playerId = playerId;
        this.level = level;
        this.status = AttemptStatus.STARTED;
        this.startedAt = now;
        this.expiresAt = expiresAt;
    }

    void won(int score, int stars, long coins, Instant now) {
        finish(AttemptStatus.WON, now);
        this.score = score;
        this.stars = stars;
        this.coinsAwarded = coins;
    }

    void lost(Instant now) {
        finish(AttemptStatus.LOST, now);
        this.score = 0;
        this.stars = 0;
        this.coinsAwarded = 0L;
    }

    void expired(Instant now) {
        finish(AttemptStatus.EXPIRED, now);
    }

    private void finish(AttemptStatus to, Instant now) {
        if (status != AttemptStatus.STARTED) {
            throw new IllegalStateException("attempt already " + status);
        }
        this.status = to;
        this.finishedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public int getLevel() {
        return level;
    }

    public AttemptStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Integer getScore() {
        return score;
    }

    public Integer getStars() {
        return stars;
    }

    public Long getCoinsAwarded() {
        return coinsAwarded;
    }
}
