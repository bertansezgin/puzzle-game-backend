package com.bertansezgin.puzzle.leaderboard;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** PostgreSQL side of the weekly leaderboard: the source of truth Redis is rebuilt from. */
@Repository
public class WeeklyScoreRepository {

    private final JdbcTemplate jdbc;

    public WeeklyScoreRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Adds to a player's weekly total in one atomic statement; no read-modify-write race. */
    public void add(String week, UUID playerId, long delta, Instant now) {
        jdbc.update("""
                insert into weekly_score (week_key, player_id, score, updated_at) values (?, ?, ?, ?)
                on conflict (week_key, player_id)
                do update set score = weekly_score.score + excluded.score, updated_at = excluded.updated_at
                """, week, playerId, delta, java.sql.Timestamp.from(now));
    }

    public Optional<Long> score(String week, UUID playerId) {
        return jdbc.query("select score from weekly_score where week_key = ? and player_id = ?",
                (rs, i) -> rs.getLong(1), week, playerId).stream().findFirst();
    }

    /** 1-based rank by counting players with a higher score (ties share a rank). */
    public long rank(String week, long score) {
        Long higher = jdbc.queryForObject(
                "select count(*) from weekly_score where week_key = ? and score > ?", Long.class, week, score);
        return higher + 1;
    }

    public void forEach(String week, int batch, java.util.function.Consumer<List<Entry>> consumer) {
        // PostgreSQL orders uuids as unsigned bytes, so the all-zero uuid is the smallest.
        // (new UUID(Long.MIN_VALUE, ...) is 8000...: it would skip about half of all players.)
        UUID after = new UUID(0L, 0L);
        while (true) {
            List<Entry> page = jdbc.query("""
                    select player_id, score from weekly_score
                    where week_key = ? and player_id > ? order by player_id limit ?
                    """, (rs, i) -> new Entry(rs.getObject(1, UUID.class), rs.getLong(2)), week, after, batch);
            if (page.isEmpty()) {
                return;
            }
            consumer.accept(page);
            after = page.get(page.size() - 1).playerId();
        }
    }

    public record Entry(UUID playerId, long score) {
    }
}
