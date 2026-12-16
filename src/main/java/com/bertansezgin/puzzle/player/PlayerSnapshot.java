package com.bertansezgin.puzzle.player;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** What is cached in Redis: stored fields only. Lives are derived from these at read time. */
public record PlayerSnapshot(UUID id, String displayName, long coins, int livesStored,
                             Instant livesUpdatedAt, int highestLevel) implements Serializable {

    static PlayerSnapshot of(Player p) {
        return new PlayerSnapshot(p.getId(), p.getDisplayName(), p.getCoins(), p.getLivesStored(),
                p.getLivesUpdatedAt(), p.getHighestLevel());
    }
}
