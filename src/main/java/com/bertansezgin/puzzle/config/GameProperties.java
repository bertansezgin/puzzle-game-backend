package com.bertansezgin.puzzle.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("game")
public record GameProperties(Jwt jwt, Lives lives, Attempt attempt, Levels levels,
                             Duration profileCacheTtl, Bench bench) {

    public record Jwt(String secret, Duration ttl) {
    }

    public record Lives(int max, Duration regen) {
    }

    public record Attempt(Duration ttl, Duration minDuration) {
    }

    public record Levels(int count) {
    }

    public record Bench(boolean sqlRankEnabled) {
    }
}
