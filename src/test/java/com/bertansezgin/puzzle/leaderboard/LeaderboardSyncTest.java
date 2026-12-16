package com.bertansezgin.puzzle.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

class LeaderboardSyncTest {

    final RedisLeaderboard board = mock(RedisLeaderboard.class);
    final WeeklyScoreRepository scores = mock(WeeklyScoreRepository.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-12-16T12:00:00Z"), ZoneOffset.UTC);
    final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    final LeaderboardSync sync = new LeaderboardSync(board, scores, clock, meters);

    @Test
    void failedRedisWriteMarksBoardForRebuild() {
        doThrow(new RedisConnectionFailureException("down")).when(board).add(anyString(), any(UUID.class), anyLong());

        sync.onScore(new ScoreRecorded("2026-W51", UUID.randomUUID(), 500));

        assertThat(sync.isDirty()).isTrue();
        assertThat(meters.get("leaderboard.redis.write.failures").gauge().value()).isEqualTo(1.0);

        sync.repairIfDirty();
        verify(board).startRebuild("2026-W51");
        verify(board).finishRebuild("2026-W51");
        assertThat(sync.isDirty()).isFalse();
    }

    @Test
    void failedRebuildStaysDirtyAndIsRetried() {
        doThrow(new RedisConnectionFailureException("down")).when(board).add(anyString(), any(UUID.class), anyLong());
        sync.onScore(new ScoreRecorded("2026-W51", UUID.randomUUID(), 500));
        doThrow(new RedisConnectionFailureException("still down")).when(board).startRebuild(anyString());

        sync.repairIfDirty();

        assertThat(sync.isDirty()).isTrue();
    }

    @Test
    void healthyBoardIsNotRebuilt() {
        sync.onScore(new ScoreRecorded("2026-W51", UUID.randomUUID(), 500));
        sync.repairIfDirty();
        verify(board, never()).startRebuild(anyString());
    }
}
