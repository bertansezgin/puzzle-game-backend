package com.bertansezgin.puzzle.level;

import org.springframework.stereotype.Component;

/**
 * Per-level limits the server checks before trusting a result. A real game would load these from
 * level data; here they follow a formula so any level number works.
 */
@Component
public class LevelRules {

    /** Highest score a level can produce; anything above is rejected as tampered. */
    public int maxScore(int level) {
        return 1_000 + 50 * level;
    }

    /** Stars for a won level: 1 for clearing, 2 from half of the max score, 3 from 80 percent. */
    public int stars(int level, int score) {
        int max = maxScore(level);
        if (score * 10L >= max * 8L) {
            return 3;
        }
        if (score * 2L >= max) {
            return 2;
        }
        return 1;
    }
}
