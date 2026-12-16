package com.bertansezgin.puzzle.leaderboard;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.bertansezgin.puzzle.common.GameException;
import com.bertansezgin.puzzle.config.GameProperties;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

    private final RedisLeaderboard board;
    private final WeeklyScoreRepository scores;
    private final PlayerNames names;
    private final GameProperties props;
    private final Clock clock;

    public LeaderboardController(RedisLeaderboard board, WeeklyScoreRepository scores, PlayerNames names,
                                 GameProperties props, Clock clock) {
        this.board = board;
        this.scores = scores;
        this.names = names;
        this.props = props;
        this.clock = clock;
    }

    @GetMapping("/weekly")
    public List<Entry> top(@RequestParam(defaultValue = "100") int limit) {
        int n = Math.min(Math.max(limit, 1), 100);
        var rows = board.top(WeekKey.of(clock.instant()), n);
        Map<UUID, String> byId = names.namesOf(rows.stream().map(RedisLeaderboard.Row::playerId).toList());
        return rows.stream().map(r -> new Entry(r.rank(), r.playerId(), byId.get(r.playerId()), r.score())).toList();
    }

    /**
     * The caller's place this week. {@code source=sql} answers from PostgreSQL instead of Redis; it is
     * off unless game.bench.sql-rank-enabled is set, and exists only to compare the two in the load test.
     */
    @GetMapping("/weekly/me")
    public Mine me(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "redis") String source) {
        UUID id = UUID.fromString(jwt.getSubject());
        String week = WeekKey.of(clock.instant());
        if ("sql".equals(source)) {
            if (!props.bench().sqlRankEnabled()) {
                throw new GameException(HttpStatus.NOT_FOUND, "NOT_FOUND", "unknown source");
            }
            return scores.score(week, id).map(s -> new Mine(scores.rank(week, s), s)).orElse(new Mine(null, 0));
        }
        Long rank = board.rank(week, id);
        Double score = board.score(week, id);
        return new Mine(rank, score == null ? 0 : score.longValue());
    }

    public record Entry(long rank, UUID playerId, String displayName, long score) {
    }

    public record Mine(Long rank, long score) {
    }
}
