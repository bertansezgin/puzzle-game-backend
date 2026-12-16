package com.bertansezgin.puzzle.leaderboard;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Component;

/**
 * Weekly leaderboard as a Redis sorted set: member = player id, score = weekly total. Top-N and a
 * player's rank are O(log n) reads instead of a count over the whole table.
 */
@Component
public class RedisLeaderboard {

    /** Keep last week's board readable for a while after the week ends. */
    static final Duration KEEP = Duration.ofDays(14);

    private final StringRedisTemplate redis;

    public RedisLeaderboard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    static String key(String week) {
        return "lb:weekly:" + week;
    }

    public void add(String week, UUID playerId, long delta) {
        redis.opsForZSet().incrementScore(key(week), playerId.toString(), delta);
        redis.expire(key(week), KEEP);
    }

    public boolean exists(String week) {
        return Boolean.TRUE.equals(redis.hasKey(key(week)));
    }

    /** 1-based rank, or null if the player has no score this week. */
    public Long rank(String week, UUID playerId) {
        Long r = redis.opsForZSet().reverseRank(key(week), playerId.toString());
        return r == null ? null : r + 1;
    }

    public Double score(String week, UUID playerId) {
        return redis.opsForZSet().score(key(week), playerId.toString());
    }

    public List<Row> top(String week, int limit) {
        var tuples = redis.opsForZSet().reverseRangeWithScores(key(week), 0, limit - 1);
        List<Row> rows = new ArrayList<>();
        if (tuples == null) {
            return rows;
        }
        long rank = 1;
        for (TypedTuple<String> t : tuples) {
            rows.add(new Row(rank++, UUID.fromString(t.getValue()), t.getScore().longValue()));
        }
        return rows;
    }

    /** Rebuild step 1: start an empty board under a temporary key. */
    public void startRebuild(String week) {
        redis.delete(rebuildKey(week));
    }

    /** Rebuild step 2: one ZADD per batch of players. */
    public void addToRebuild(String week, List<WeeklyScoreRepository.Entry> batch) {
        Set<TypedTuple<String>> tuples = new HashSet<>();
        for (var e : batch) {
            tuples.add(TypedTuple.of(e.playerId().toString(), (double) e.score()));
        }
        redis.opsForZSet().add(rebuildKey(week), tuples);
    }

    /** Rebuild step 3: swap the new board in with one RENAME, so readers never see half a board. */
    public void finishRebuild(String week) {
        if (Boolean.TRUE.equals(redis.hasKey(rebuildKey(week)))) {
            redis.rename(rebuildKey(week), key(week));
            redis.expire(key(week), KEEP);
        } else {
            redis.delete(key(week));
        }
    }

    private static String rebuildKey(String week) {
        return key(week) + ":rebuild";
    }

    public record Row(long rank, UUID playerId, long score) {
    }
}
