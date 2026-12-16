package com.bertansezgin.puzzle.leaderboard;

import java.util.UUID;

/** Published inside the transaction that saved the score; Redis is updated after it commits. */
public record ScoreRecorded(String week, UUID playerId, long delta) {
}
