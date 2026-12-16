package com.bertansezgin.puzzle.level;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/levels")
public class LevelController {

    private final LevelService levels;

    public LevelController(LevelService levels) {
        this.levels = levels;
    }

    @PostMapping("/{level}/attempts")
    public LevelService.Started start(@AuthenticationPrincipal Jwt jwt, @PathVariable int level) {
        return levels.start(UUID.fromString(jwt.getSubject()), level);
    }

    @PostMapping("/attempts/{attemptId}/finish")
    public LevelService.Result finish(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID attemptId,
                                      @Valid @RequestBody Finish body) {
        return levels.finish(UUID.fromString(jwt.getSubject()), attemptId, body.won(), body.score());
    }

    public record Finish(@NotNull Boolean won, @Min(0) int score) {
    }
}
