package com.bertansezgin.puzzle.reward;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import com.bertansezgin.puzzle.common.GameException;
import com.bertansezgin.puzzle.common.OptimisticRetry;
import com.bertansezgin.puzzle.player.Player;
import com.bertansezgin.puzzle.player.PlayerCache;
import com.bertansezgin.puzzle.player.PlayerRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * One daily reward per player per UTC day. The (player, date) primary key makes a second claim on
 * the same day impossible even when two requests arrive together; the loser gets the first result.
 */
@Service
public class DailyRewardService {

    private final PlayerRepository players;
    private final RewardPolicies rewards;
    private final PlayerCache cache;
    private final OptimisticRetry retry;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public DailyRewardService(PlayerRepository players, RewardPolicies rewards, PlayerCache cache,
                              OptimisticRetry retry, JdbcTemplate jdbc, Clock clock) {
        this.players = players;
        this.rewards = rewards;
        this.cache = cache;
        this.retry = retry;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Claim claim(UUID playerId) {
        return retry.run(() -> {
            LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
            var existing = jdbc.query("select streak_days, coins from daily_claim where player_id = ? and claim_date = ?",
                    (rs, i) -> new Claim(today, rs.getInt(1), rs.getLong(2), true), playerId, today);
            if (!existing.isEmpty()) {
                return existing.get(0);
            }
            Player p = players.findById(playerId).orElseThrow(() -> GameException.notFound("player"));
            Integer yesterday = jdbc.query("select streak_days from daily_claim where player_id = ? and claim_date = ?",
                    (rs, i) -> rs.getInt(1), playerId, today.minusDays(1)).stream().findFirst().orElse(null);
            int streak = yesterday == null ? 1 : yesterday + 1;
            long coins = rewards.coins(RewardType.DAILY_LOGIN, RewardContext.dailyLogin(streak));

            int inserted = jdbc.update("""
                    insert into daily_claim (player_id, claim_date, streak_days, coins) values (?, ?, ?, ?)
                    on conflict do nothing
                    """, playerId, today, streak, coins);
            if (inserted == 0) {
                // A parallel request claimed first; rolling back and retrying returns its result.
                throw new org.springframework.dao.OptimisticLockingFailureException("daily reward claimed concurrently");
            }
            p.addCoins(coins);
            cache.evictAfterCommit(playerId);
            return new Claim(today, streak, coins, false);
        });
    }

    public record Claim(LocalDate date, int streakDays, long coins, boolean alreadyClaimed) {
    }
}
