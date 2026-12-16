package com.bertansezgin.puzzle.leaderboard;

import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Keeps the Redis board in step with PostgreSQL.
 * <p>
 * Normal path: after the score transaction commits, ZINCRBY the same delta. Writing to Redis before
 * commit could count a score whose transaction then rolls back.
 * <p>
 * Failure path: if Redis is down at that moment, PostgreSQL still has the score but Redis misses it.
 * The board is marked dirty and rebuilt from PostgreSQL on the next check. A missed increment
 * cannot be safely replayed later (ZINCRBY is not idempotent), so a full rebuild is the repair.
 */
@Component
public class LeaderboardSync {

    private static final Logger log = LoggerFactory.getLogger(LeaderboardSync.class);
    static final int BATCH = 5_000;

    private final RedisLeaderboard board;
    private final WeeklyScoreRepository scores;
    private final Clock clock;
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicLong failures;

    public LeaderboardSync(RedisLeaderboard board, WeeklyScoreRepository scores, Clock clock, MeterRegistry meters) {
        this.board = board;
        this.scores = scores;
        this.clock = clock;
        this.failures = meters.gauge("leaderboard.redis.write.failures", new AtomicLong());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onScore(ScoreRecorded e) {
        try {
            board.add(e.week(), e.playerId(), e.delta());
        } catch (RuntimeException ex) {
            failures.incrementAndGet();
            dirty.set(true);
            log.warn("leaderboard write failed, will rebuild {} from PostgreSQL: {}", e.week(), ex.getMessage());
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        String week = WeekKey.of(clock.instant());
        try {
            if (!board.exists(week)) {
                rebuild(week);
            }
        } catch (RuntimeException ex) {
            dirty.set(true);
            log.warn("leaderboard check at startup failed: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${game.leaderboard.repair-interval:60s}")
    public void repairIfDirty() {
        if (dirty.compareAndSet(true, false)) {
            try {
                rebuild(WeekKey.of(clock.instant()));
            } catch (RuntimeException ex) {
                dirty.set(true);
                log.warn("leaderboard rebuild failed, will retry: {}", ex.getMessage());
            }
        }
    }

    public void rebuild(String week) {
        long started = System.nanoTime();
        AtomicLong rows = new AtomicLong();
        board.startRebuild(week);
        scores.forEach(week, BATCH, batch -> {
            board.addToRebuild(week, batch);
            rows.addAndGet(batch.size());
        });
        board.finishRebuild(week);
        log.info("rebuilt leaderboard {} from PostgreSQL: {} players in {} ms", week, rows.get(),
                (System.nanoTime() - started) / 1_000_000);
    }

    boolean isDirty() {
        return dirty.get();
    }
}
