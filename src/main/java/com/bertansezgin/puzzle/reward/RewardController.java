package com.bertansezgin.puzzle.reward;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rewards")
public class RewardController {

    private final DailyRewardService daily;

    public RewardController(DailyRewardService daily) {
        this.daily = daily;
    }

    @PostMapping("/daily")
    public DailyRewardService.Claim daily(@AuthenticationPrincipal Jwt jwt) {
        return daily.claim(UUID.fromString(jwt.getSubject()));
    }
}
