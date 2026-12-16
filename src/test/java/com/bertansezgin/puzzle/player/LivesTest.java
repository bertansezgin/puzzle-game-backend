package com.bertansezgin.puzzle.player;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class LivesTest {

    final Lives lives = new Lives(5, Duration.ofMinutes(30));
    final Instant t0 = Instant.parse("2026-12-14T10:00:00Z");

    @Test
    void fullPlayerStaysFull() {
        assertThat(lives.current(5, t0, t0.plus(Duration.ofDays(3)))).isEqualTo(5);
        assertThat(lives.nextLifeAt(5, t0, t0)).isNull();
    }

    @Test
    void regeneratesOneLifePerIntervalUpToMax() {
        assertThat(lives.current(1, t0, t0.plus(Duration.ofMinutes(29)))).isEqualTo(1);
        assertThat(lives.current(1, t0, t0.plus(Duration.ofMinutes(30)))).isEqualTo(2);
        assertThat(lives.current(1, t0, t0.plus(Duration.ofMinutes(95)))).isEqualTo(4);
        assertThat(lives.current(1, t0, t0.plus(Duration.ofHours(10)))).isEqualTo(5);
    }

    @Test
    void timerStartsWhenFirstLifeIsUsed() {
        Lives.State s = lives.take(5, t0.minus(Duration.ofDays(1)), t0);
        assertThat(s.stored()).isEqualTo(4);
        assertThat(lives.nextLifeAt(s.stored(), s.storedAt(), t0)).isEqualTo(t0.plus(Duration.ofMinutes(30)));
    }

    @Test
    void takingALifeKeepsProgressTowardsTheNextOne() {
        // 1 stored at t0; 40 minutes later: 2 lives and 10 minutes towards the third.
        Instant now = t0.plus(Duration.ofMinutes(40));
        Lives.State s = lives.take(1, t0, now);
        assertThat(s.stored()).isEqualTo(1);
        assertThat(lives.nextLifeAt(s.stored(), s.storedAt(), now)).isEqualTo(t0.plus(Duration.ofMinutes(60)));
    }

    @Test
    void cannotTakeFromZero() {
        assertThatThrownBy(() -> lives.take(0, t0, t0.plus(Duration.ofMinutes(10))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void storedTimeInTheFutureGivesNothingExtra() {
        // Only server time is ever stored; this guards against a clock that moved backwards.
        assertThat(lives.current(2, t0.plus(Duration.ofHours(1)), t0)).isEqualTo(2);
    }

    @Test
    void givingBackAtMaxMinusOneFillsUp() {
        Lives.State s = lives.giveBack(4, t0, t0.plus(Duration.ofMinutes(5)));
        assertThat(s.stored()).isEqualTo(5);
    }
}
