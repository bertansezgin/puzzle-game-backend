package com.bertansezgin.puzzle.leaderboard;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.IsoFields;

/** ISO week in UTC, e.g. "2026-W51". The weekly leaderboard resets when the key changes. */
public final class WeekKey {

    private WeekKey() {
    }

    public static String of(Instant instant) {
        LocalDate d = instant.atZone(ZoneOffset.UTC).toLocalDate();
        return String.format("%d-W%02d", d.get(IsoFields.WEEK_BASED_YEAR), d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
    }
}
