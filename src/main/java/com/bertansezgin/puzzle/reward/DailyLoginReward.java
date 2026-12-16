package com.bertansezgin.puzzle.reward;

import org.springframework.stereotype.Component;

/** 50 coins a day, 10 more for each day of an unbroken streak, capped at the seventh day. */
@Component
class DailyLoginReward implements RewardPolicy {

    static final long BASE = 50;
    static final long PER_STREAK_DAY = 10;
    static final int STREAK_CAP = 7;

    @Override
    public RewardType type() {
        return RewardType.DAILY_LOGIN;
    }

    @Override
    public long coins(RewardContext c) {
        int streak = Math.min(Math.max(c.streakDays(), 1), STREAK_CAP);
        return BASE + PER_STREAK_DAY * (streak - 1);
    }
}
