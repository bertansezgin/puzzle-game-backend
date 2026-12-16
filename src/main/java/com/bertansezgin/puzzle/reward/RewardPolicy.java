package com.bertansezgin.puzzle.reward;

/**
 * Strategy: one implementation per reward kind. New kinds (events, ads, purchases) are added as new
 * policies without touching the code that grants coins.
 */
public interface RewardPolicy {

    RewardType type();

    long coins(RewardContext context);
}
