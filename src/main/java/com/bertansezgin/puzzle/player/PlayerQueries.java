package com.bertansezgin.puzzle.player;

import java.util.UUID;

import com.bertansezgin.puzzle.common.GameException;
import com.bertansezgin.puzzle.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cached profile reads. Every write path evicts the entry (see PlayerCache). */
@Service
public class PlayerQueries {

    private final PlayerRepository players;

    public PlayerQueries(PlayerRepository players) {
        this.players = players;
    }

    @Cacheable(cacheNames = CacheConfig.PROFILES, key = "#playerId")
    @Transactional(readOnly = true)
    public PlayerSnapshot snapshot(UUID playerId) {
        return players.findById(playerId).map(PlayerSnapshot::of)
                .orElseThrow(() -> GameException.notFound("player"));
    }
}
