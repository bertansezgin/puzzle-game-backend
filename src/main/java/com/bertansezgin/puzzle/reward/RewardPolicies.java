package com.bertansezgin.puzzle.reward;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/** Looks up the policy for a reward kind; fails at startup if a kind has none or two. */
@Component
public class RewardPolicies {

    private final Map<RewardType, RewardPolicy> byType = new EnumMap<>(RewardType.class);

    public RewardPolicies(List<RewardPolicy> policies) {
        for (RewardPolicy p : policies) {
            if (byType.put(p.type(), p) != null) {
                throw new IllegalStateException("two reward policies for " + p.type());
            }
        }
        for (RewardType t : RewardType.values()) {
            if (!byType.containsKey(t)) {
                throw new IllegalStateException("no reward policy for " + t);
            }
        }
    }

    public long coins(RewardType type, RewardContext context) {
        return byType.get(type).coins(context);
    }
}
