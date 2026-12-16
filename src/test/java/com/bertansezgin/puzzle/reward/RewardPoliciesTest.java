package com.bertansezgin.puzzle.reward;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class RewardPoliciesTest {

    final RewardPolicies policies = new RewardPolicies(List.of(new LevelClearReward(), new DailyLoginReward()));

    @Test
    void levelClearPaysPerStarAndFirstClearBonus() {
        assertThat(policies.coins(RewardType.LEVEL_CLEAR, RewardContext.levelClear(3, 1, false))).isEqualTo(15);
        assertThat(policies.coins(RewardType.LEVEL_CLEAR, RewardContext.levelClear(3, 3, true))).isEqualTo(45);
    }

    @Test
    void dailyStreakGrowsAndIsCapped() {
        assertThat(policies.coins(RewardType.DAILY_LOGIN, RewardContext.dailyLogin(1))).isEqualTo(50);
        assertThat(policies.coins(RewardType.DAILY_LOGIN, RewardContext.dailyLogin(3))).isEqualTo(70);
        assertThat(policies.coins(RewardType.DAILY_LOGIN, RewardContext.dailyLogin(30))).isEqualTo(110);
    }

    @Test
    void everyRewardTypeNeedsExactlyOnePolicy() {
        assertThatThrownBy(() -> new RewardPolicies(List.of(new LevelClearReward())))
                .hasMessageContaining("DAILY_LOGIN");
        assertThatThrownBy(() -> new RewardPolicies(List.of(new LevelClearReward(), new LevelClearReward(), new DailyLoginReward())))
                .hasMessageContaining("two");
    }
}
