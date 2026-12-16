package com.bertansezgin.puzzle.player;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Version;

@Entity
public class Player {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String deviceId;

    @Column(nullable = false)
    private String displayName;

    private long coins;
    private int livesStored;
    private Instant livesUpdatedAt;
    private int highestLevel;
    private Instant createdAt;

    /** Optimistic lock: two requests that change the same player cannot both commit stale values. */
    @Version
    private long version;

    protected Player() {
    }

    public Player(String deviceId, String displayName, int maxLives, Instant now) {
        this.id = UUID.randomUUID();
        this.deviceId = deviceId;
        this.displayName = displayName;
        this.livesStored = maxLives;
        this.livesUpdatedAt = now;
        this.createdAt = now;
    }

    public void setLives(Lives.State state) {
        this.livesStored = state.stored();
        this.livesUpdatedAt = state.storedAt();
    }

    public void addCoins(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        this.coins += amount;
    }

    public void cleared(int level) {
        this.highestLevel = Math.max(highestLevel, level);
    }

    public UUID getId() {
        return id;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public long getCoins() {
        return coins;
    }

    public int getLivesStored() {
        return livesStored;
    }

    public Instant getLivesUpdatedAt() {
        return livesUpdatedAt;
    }

    public int getHighestLevel() {
        return highestLevel;
    }
}
