package com.bertansezgin.puzzle.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.bertansezgin.puzzle.config.GameProperties;
import com.bertansezgin.puzzle.leaderboard.PlayerNames;
import com.bertansezgin.puzzle.player.Player;
import com.bertansezgin.puzzle.player.PlayerRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Guest login by device id, as casual games do on first launch: the first call creates the player,
 * later calls return a new token for the same player. A device id alone is a weak credential; a
 * real game links it to a platform account (Game Center, Google Play Games) — out of scope here.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final PlayerRepository players;
    private final PlayerNames names;
    private final JwtEncoder encoder;
    private final TransactionTemplate tx;
    private final GameProperties props;
    private final Clock clock;

    public AuthController(PlayerRepository players, PlayerNames names, JwtEncoder encoder,
                          TransactionTemplate tx, GameProperties props, Clock clock) {
        this.players = players;
        this.names = names;
        this.encoder = encoder;
        this.tx = tx;
        this.props = props;
        this.clock = clock;
    }

    @PostMapping("/device")
    public Token device(@Valid @RequestBody DeviceLogin req) {
        Player player = findOrCreate(req);
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(player.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plus(props.jwt().ttl()))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Token(token, player.getId());
    }

    private Player findOrCreate(DeviceLogin req) {
        try {
            return tx.execute(s -> players.findByDeviceId(req.deviceId()).orElseGet(() -> {
                String name = req.displayName() == null || req.displayName().isBlank()
                        ? "Player" + req.deviceId().substring(0, 4) : req.displayName().strip();
                Player p = players.save(new Player(req.deviceId(), name, props.lives().max(), clock.instant()));
                names.remember(p.getId(), p.getDisplayName());
                return p;
            }));
        } catch (DataIntegrityViolationException e) {
            // Two first launches from the same device raced; the other one created the player.
            return players.findByDeviceId(req.deviceId()).orElseThrow(() -> e);
        }
    }

    public record DeviceLogin(
            @NotBlank @Size(min = 16, max = 64) @Pattern(regexp = "[A-Za-z0-9-]+") String deviceId,
            @Size(max = 32) String displayName) {
    }

    public record Token(String token, UUID playerId) {
    }
}
