package com.bertansezgin.puzzle.level;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.bertansezgin.puzzle.common.GameException;
import com.bertansezgin.puzzle.common.OptimisticRetry;
import com.bertansezgin.puzzle.config.GameProperties;
import com.bertansezgin.puzzle.leaderboard.ScoreRecorded;
import com.bertansezgin.puzzle.leaderboard.WeekKey;
import com.bertansezgin.puzzle.leaderboard.WeeklyScoreRepository;
import com.bertansezgin.puzzle.player.Lives;
import com.bertansezgin.puzzle.player.Player;
import com.bertansezgin.puzzle.player.PlayerCache;
import com.bertansezgin.puzzle.player.PlayerRepository;
import com.bertansezgin.puzzle.reward.RewardContext;
import com.bertansezgin.puzzle.reward.RewardPolicies;
import com.bertansezgin.puzzle.reward.RewardType;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Starting and finishing a level.
 * <p>
 * Start: the server takes a life and issues an attempt id. Finish: the client sends the id back with
 * the result; the server checks it (owner, still open, not expired, played long enough, score possible
 * for the level) before paying anything. Finishing the same attempt twice returns the first result and
 * pays nothing more, so a client may safely retry after a timeout.
 */
@Service
public class LevelService {

    private final PlayerRepository players;
    private final LevelAttemptRepository attempts;
    private final WeeklyScoreRepository weeklyScores;
    private final RewardPolicies rewards;
    private final LevelRules rules;
    private final PlayerCache cache;
    private final OptimisticRetry retry;
    private final ApplicationEventPublisher events;
    private final GameProperties props;
    private final Lives lives;
    private final Clock clock;

    public LevelService(PlayerRepository players, LevelAttemptRepository attempts,
                        WeeklyScoreRepository weeklyScores, RewardPolicies rewards, LevelRules rules,
                        PlayerCache cache, OptimisticRetry retry, ApplicationEventPublisher events,
                        GameProperties props, Clock clock) {
        this.players = players;
        this.attempts = attempts;
        this.weeklyScores = weeklyScores;
        this.rewards = rewards;
        this.rules = rules;
        this.cache = cache;
        this.retry = retry;
        this.events = events;
        this.props = props;
        this.lives = new Lives(props.lives().max(), props.lives().regen());
        this.clock = clock;
    }

    public Started start(UUID playerId, int level) {
        return retry.run(() -> {
            Instant now = clock.instant();
            Player p = players.findById(playerId).orElseThrow(() -> GameException.notFound("player"));
            if (level < 1 || level > props.levels().count()) {
                throw new GameException(HttpStatus.BAD_REQUEST, "NO_SUCH_LEVEL", "level " + level + " does not exist");
            }
            if (level > p.getHighestLevel() + 1) {
                throw new GameException(HttpStatus.CONFLICT, "LEVEL_LOCKED", "clear level " + (p.getHighestLevel() + 1) + " first");
            }
            if (lives.current(p.getLivesStored(), p.getLivesUpdatedAt(), now) == 0) {
                throw new GameException(HttpStatus.CONFLICT, "NO_LIVES", "no lives left");
            }
            p.setLives(lives.take(p.getLivesStored(), p.getLivesUpdatedAt(), now));
            LevelAttempt a = attempts.save(new LevelAttempt(playerId, level, now, now.plus(props.attempt().ttl())));
            cache.evictAfterCommit(playerId);
            return new Started(a.getId(), level, a.getExpiresAt());
        });
    }

    public Result finish(UUID playerId, UUID attemptId, boolean won, int score) {
        return retry.run(() -> {
            Instant now = clock.instant();
            LevelAttempt a = attempts.findById(attemptId)
                    .filter(x -> x.getPlayerId().equals(playerId))
                    .orElseThrow(() -> GameException.notFound("attempt"));

            if (a.getStatus() == AttemptStatus.WON || a.getStatus() == AttemptStatus.LOST) {
                return Result.of(a, true); // same request again: answer as before, pay nothing
            }
            if (a.getStatus() == AttemptStatus.EXPIRED || now.isAfter(a.getExpiresAt())) {
                if (a.getStatus() == AttemptStatus.STARTED) {
                    a.expired(now);
                }
                throw new GameException(HttpStatus.CONFLICT, "ATTEMPT_EXPIRED", "attempt expired");
            }

            Player p = players.findById(playerId).orElseThrow(() -> GameException.notFound("player"));
            if (!won) {
                a.lost(now);
                return Result.of(a, false);
            }
            checkPlausible(a, score, now);

            boolean firstClear = a.getLevel() > p.getHighestLevel();
            int stars = rules.stars(a.getLevel(), score);
            long coins = rewards.coins(RewardType.LEVEL_CLEAR, RewardContext.levelClear(a.getLevel(), stars, firstClear));
            a.won(score, stars, coins, now);
            p.addCoins(coins);
            p.cleared(a.getLevel());
            // A won level gives its life back, as in most casual puzzle games.
            p.setLives(lives.giveBack(p.getLivesStored(), p.getLivesUpdatedAt(), now));

            String week = WeekKey.of(now);
            weeklyScores.add(week, playerId, score, now);
            events.publishEvent(new ScoreRecorded(week, playerId, score));
            cache.evictAfterCommit(playerId);
            return Result.of(a, false);
        });
    }

    private void checkPlausible(LevelAttempt a, int score, Instant now) {
        if (score < 0 || score > rules.maxScore(a.getLevel())) {
            throw new GameException(HttpStatus.UNPROCESSABLE_ENTITY, "IMPOSSIBLE_SCORE",
                    "score " + score + " is not possible on level " + a.getLevel());
        }
        if (Duration.between(a.getStartedAt(), now).compareTo(props.attempt().minDuration()) < 0) {
            throw new GameException(HttpStatus.UNPROCESSABLE_ENTITY, "TOO_FAST", "level finished too quickly");
        }
    }

    public record Started(UUID attemptId, int level, Instant expiresAt) {
    }

    public record Result(UUID attemptId, String status, Integer score, Integer stars, Long coinsAwarded,
                         boolean replayed) {
        static Result of(LevelAttempt a, boolean replayed) {
            return new Result(a.getId(), a.getStatus().name(), a.getScore(), a.getStars(), a.getCoinsAwarded(), replayed);
        }
    }
}
