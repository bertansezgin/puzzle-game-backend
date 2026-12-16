package com.bertansezgin.puzzle.reward;

import org.springframework.stereotype.Component;

/** 10 coins for a clear, 5 more per star, and a one-time bonus the first time a level is cleared. */
@Component
class LevelClearReward implements RewardPolicy {

    static final long BASE = 10;
    static final long PER_STAR = 5;
    static final long FIRST_CLEAR_BONUS = 20;

    @Override
    public RewardType type() {
        return RewardType.LEVEL_CLEAR;
    }

    @Override
    public long coins(RewardContext c) {
        return BASE + PER_STAR * c.stars() + (c.firstClear() ? FIRST_CLEAR_BONUS : 0);
    }
}
