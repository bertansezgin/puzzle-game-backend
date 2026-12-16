package com.bertansezgin.puzzle.leaderboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.bertansezgin.puzzle.player.Player;
import com.bertansezgin.puzzle.player.PlayerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Display names for leaderboard rows: one HMGET to Redis, PostgreSQL only for names Redis lacks. */
@Component
public class PlayerNames {

    private static final Logger log = LoggerFactory.getLogger(PlayerNames.class);
    static final String KEY = "player:names";

    private final StringRedisTemplate redis;
    private final PlayerRepository players;

    public PlayerNames(StringRedisTemplate redis, PlayerRepository players) {
        this.redis = redis;
        this.players = players;
    }

    public void remember(UUID playerId, String name) {
        try {
            redis.opsForHash().put(KEY, playerId.toString(), name);
        } catch (RuntimeException e) {
            log.warn("could not cache name of {}: {}", playerId, e.getMessage());
        }
    }

    public Map<UUID, String> namesOf(List<UUID> ids) {
        Map<UUID, String> out = new HashMap<>();
        List<Object> keys = new ArrayList<>(ids.stream().map(UUID::toString).toList());
        List<Object> values = redis.opsForHash().multiGet(KEY, keys);
        List<UUID> missing = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            Object v = values.get(i);
            if (v == null) {
                missing.add(ids.get(i));
            } else {
                out.put(ids.get(i), (String) v);
            }
        }
        if (!missing.isEmpty()) {
            for (Player p : players.findAllById(missing)) {
                out.put(p.getId(), p.getDisplayName());
                remember(p.getId(), p.getDisplayName());
            }
        }
        return out;
    }
}
