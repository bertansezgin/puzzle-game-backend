package com.bertansezgin.puzzle.player;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.bertansezgin.puzzle.config.GameProperties;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/players")
public class PlayerController {

    private final PlayerQueries queries;
    private final Lives lives;
    private final Clock clock;

    public PlayerController(PlayerQueries queries, GameProperties props, Clock clock) {
        this.queries = queries;
        this.lives = new Lives(props.lives().max(), props.lives().regen());
        this.clock = clock;
    }

    @GetMapping("/me")
    public Profile me(@AuthenticationPrincipal Jwt jwt) {
        PlayerSnapshot s = queries.snapshot(UUID.fromString(jwt.getSubject()));
        Instant now = clock.instant();
        return new Profile(s.id(), s.displayName(), s.coins(),
                lives.current(s.livesStored(), s.livesUpdatedAt(), now),
                lives.nextLifeAt(s.livesStored(), s.livesUpdatedAt(), now),
                s.highestLevel());
    }

    public record Profile(UUID id, String displayName, long coins, int lives, Instant nextLifeAt,
                          int highestLevel) {
    }
}
