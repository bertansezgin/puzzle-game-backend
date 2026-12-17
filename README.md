# Puzzle game backend

Server side of a single-player casual puzzle game (levels, stars, coins, lives, daily reward,
weekly leaderboard), written in Java 21 with Spring Boot 4, PostgreSQL and Redis.

The point of the project is the parts a game server has to get right even when the game is
simple: never trusting the client, never paying a reward twice, keeping lives honest when the
phone's clock is wrong, and answering "what is my rank this week?" fast for a large player base.

```
docker compose up        # PostgreSQL, Redis and the API on :8080
./mvnw verify            # 30 tests; integration tests start PostgreSQL and Redis with Testcontainers
```

## Architecture

```mermaid
flowchart LR
    C[Game client] -- JWT --> API[Spring Boot API]
    API -- players, attempts, coins,<br>daily claims, weekly scores --> PG[(PostgreSQL<br>source of truth)]
    API -- after commit: ZINCRBY --> R[(Redis)]
    API -- ZREVRANK / ZREVRANGE --> R
    API -- profile cache --> R
    PG -. rebuild on startup<br>or after a failed write .-> R
```

| Package | What it does |
|---|---|
| `auth` | Guest login by device id; issues a signed JWT (HS256) |
| `player` | Player row, profile endpoint, life regeneration (`Lives`), profile cache |
| `level` | Level attempts: start, finish, server-side checks |
| `reward` | Coin rewards as strategies (`RewardPolicy`), daily reward |
| `leaderboard` | Weekly scores in PostgreSQL, sorted set in Redis, sync and rebuild |

## API

| Method | Path | |
|---|---|---|
| POST | `/api/auth/device` | `{deviceId, displayName?}` → `{token, playerId}` |
| GET | `/api/players/me` | coins, lives, next life time, highest level |
| POST | `/api/levels/{level}/attempts` | takes a life, returns `attemptId` |
| POST | `/api/levels/attempts/{id}/finish` | `{won, score}` → stars and coins |
| POST | `/api/rewards/daily` | daily coins, streak |
| GET | `/api/leaderboard/weekly` | top 100 this week |
| GET | `/api/leaderboard/weekly/me` | your rank and score this week |

OpenAPI description: `/v3/api-docs`.

## Why it is built this way

**The client is not trusted.** Starting a level returns an attempt id issued by the server. Finishing
must send that id back. Before paying, the server checks that the attempt belongs to the caller, is
still open, has not expired (30 min), lasted at least 5 seconds, and that the score is possible on
that level. A result with no issued attempt, an impossible score or a repeat earns nothing. The
server does not check that the level was really played: a client that waits 5 seconds and sends a
possible score gets paid. Closing that gap needs the game to send its moves so the server can replay
them, which is out of scope here.

**Rewards are paid once.** The attempt id is also the idempotency key. If the client times out and
sends the same finish again, it gets the first answer back with `replayed: true` and no new coins.
The daily reward uses the `(player, date)` primary key the same way.

**Optimistic locking on the player row.** `Player` has a `@Version` column. Two requests that change
the same player (two finishes, ten parallel level starts) cannot both commit what they read; the
loser is retried in a new transaction (`OptimisticRetry`) and sees the winner's result. I chose this
over `SELECT ... FOR UPDATE` because conflicts on one player are rare (one person, one phone), so
not holding row locks is cheaper in the common case. The tests fire 10 starts at once at a player
with 5 lives: exactly 5 succeed. An atomic `UPDATE ... SET coins = coins + x` would be enough for coins
alone, but a finish changes coins, lives and the highest level together under rules that read the
current values, so the whole row is versioned. Isolation is PostgreSQL's default, READ COMMITTED;
the version check is what prevents lost updates.

**Lives are computed, not refilled.** No scheduled job adds lives. The row stores a count and the
server time it was stored; the current count is derived from server time on every read
(`Lives.current`). Changing the phone's clock changes nothing. Using a life keeps the minutes already
earned towards the next one. All game time is UTC, and the clock is injected, so tests move time
instead of sleeping.

**PostgreSQL is the source of truth, Redis is a fast copy.** A win writes the weekly score to
PostgreSQL in the same transaction as the coins. Only after commit is the same amount added to the
Redis sorted set; writing to Redis first could count a score whose transaction then rolls back.

**What if the Redis write fails?** PostgreSQL has the score and Redis does not. `ZINCRBY` cannot be
replayed safely later (doing it twice double-counts), so instead the board is marked dirty and
rebuilt from PostgreSQL within a minute: written to a temporary key and swapped in with one
`RENAME`, so readers never see half a board. The app also rebuilds on startup if the key is missing,
which covers Redis losing its data. Rebuilding 1,000,000 players took 3.1 seconds on a laptop.
A failure counter is exposed as the metric `leaderboard.redis.write.failures`.

**Profile cache.** `GET /players/me` is cached in Redis; every write evicts the entry after its
transaction commits, so a concurrent reader cannot put the old row back. If Redis is down, cache
errors are logged and reads go to PostgreSQL.

**Reward rules as strategies.** Each reward kind is a `RewardPolicy`; adding one (an event, an ad
reward) is a new class, and startup fails if a kind has no policy or two.

## Measured: "what is my rank this week?"

1,000,000 players with random weekly scores. The same endpoint answers from the Redis sorted set
(`ZREVRANK`, O(log n)) or from PostgreSQL (`count(*)` of higher scores using the
`(week_key, score desc)` index). The SQL path exists only for this comparison and is off by default.
k6, constant arrival rate, 60 seconds per source, 500 logged-in players picked at random.

| Load | Source | p50 | p95 | p99 | |
|---|---|---|---|---|---|
| 10 req/s | Redis | 3.1 ms | 4.4 ms | 6.2 ms | |
| 10 req/s | PostgreSQL | 16.1 ms | 29.0 ms | 33.0 ms | |
| 200 req/s | Redis | 0.8 ms | 1.9 ms | 3.1 ms | 0 errors |
| 200 req/s | PostgreSQL | 482 ms | 2,008 ms | 3,429 ms | could not keep up: 254 of 12,000 requests never started |

Without load a SQL rank costs about 16 ms because it counts index entries, on average half a million
of them. At 200 requests a second those queries queue behind each other. Redis stays in single
milliseconds at both rates (it is faster at 200 req/s than at 10, most likely because the JVM and
connections stay warm).

Setup: Apple M3, everything (API, PostgreSQL, Redis, k6) in one Docker VM with 4 CPUs and 8 GB.
These numbers show the difference in kind, not what a production cluster would do.

To repeat it:

```
SQL_RANK_BENCH=true docker compose up -d
docker compose exec -T postgres psql -U puzzle -d puzzle -v n=1000000 -v week="'2026-W51'" < loadtest/seed.sql
docker compose exec -T redis redis-cli del lb:weekly:2026-W51 && docker compose restart app   # rebuild from PostgreSQL
SQL_RANK_BENCH=true docker compose --profile loadtest run --rm k6                              # RATE=10 for the low-load run
```

Set `week` to the current ISO week (`date -u +%G-W%V`).

## Tests

30 tests, run in CI (GitHub Actions) on every push. Integration tests use real PostgreSQL and
Redis through Testcontainers and a clock the tests move.

- the full level flow over HTTP, a repeated finish paying nothing, impossible and too-fast scores,
  another player's attempt, locked levels, expired attempts
- running out of lives and getting one back after 30 minutes of server time
- 10 parallel finishes of one attempt pay once; 10 parallel starts with 5 lives give exactly 5
- 8 parallel daily claims pay once; the streak grows the next day
- leaderboard order, losing the Redis board and rebuilding it, a 200-player rebuild across pages
- a failed Redis write marks the board dirty and the repair job rebuilds it (unit test)
- life regeneration and reward rules (unit tests)

On macOS with Colima, Testcontainers needs
`DOCKER_HOST=unix://$HOME/.colima/default/docker.sock TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`.

## Not in scope

- A game client. The API is exercised by the tests and the load test.
- Account linking. A device id alone is a weak credential; a shipped game would link it to Game
  Center or Google Play Games.
- More than one API instance. Everything except the leaderboard's "dirty" flag is already
  stateless; with several instances each tracks its own failed writes, which still triggers a rebuild.
- Splitting the weekly board. With tens of millions of players a real game puts players into
  leagues or groups of a few thousand, each its own sorted set, which also makes ranks meaningful
  to the player.
