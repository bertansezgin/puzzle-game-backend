package com.bertansezgin.puzzle.reward;

/** Facts a reward rule may look at. Fields a rule does not use are left at zero/false. */
public record RewardContext(int level, int stars, boolean firstClear, int streakDays) {

    public static RewardContext levelClear(int level, int stars, boolean firstClear) {
        return new RewardContext(level, stars, firstClear, 0);
    }

    public static RewardContext dailyLogin(int streakDays) {
        return new RewardContext(0, 0, false, streakDays);
    }
}
