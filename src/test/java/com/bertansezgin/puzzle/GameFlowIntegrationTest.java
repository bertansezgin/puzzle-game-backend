package com.bertansezgin.puzzle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.bertansezgin.puzzle.common.GameException;
import com.bertansezgin.puzzle.leaderboard.LeaderboardSync;
import com.bertansezgin.puzzle.leaderboard.WeekKey;
import com.bertansezgin.puzzle.level.LevelService;
import com.bertansezgin.puzzle.player.PlayerRepository;
import com.bertansezgin.puzzle.reward.DailyRewardService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class GameFlowIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired MutableClock clock;
    @Autowired LevelService levels;
    @Autowired DailyRewardService daily;
    @Autowired PlayerRepository players;
    @Autowired LeaderboardSync sync;
    @Autowired StringRedisTemplate redis;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    // ---- helpers -------------------------------------------------------------------------------

    record Login(String token, UUID playerId) {
    }

    Login login(String name) throws Exception {
        String device = UUID.randomUUID().toString();
        String body = mvc.perform(post("/api/auth/device").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceId\":\"" + device + "\",\"displayName\":\"" + name + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new Login(JsonPath.read(body, "$.token"), UUID.fromString(JsonPath.read(body, "$.playerId")));
    }

    UUID startViaApi(Login l, int level) throws Exception {
        String body = mvc.perform(post("/api/levels/" + level + "/attempts").header("Authorization", "Bearer " + l.token()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.attemptId"));
    }

    String finishViaApi(Login l, UUID attempt, boolean won, int score, int expectStatus) throws Exception {
        return mvc.perform(post("/api/levels/attempts/" + attempt + "/finish")
                        .header("Authorization", "Bearer " + l.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"won\":" + won + ",\"score\":" + score + "}"))
                .andExpect(status().is(expectStatus)).andReturn().getResponse().getContentAsString();
    }

    long coins(UUID playerId) {
        return players.findById(playerId).orElseThrow().getCoins();
    }

    static <T> List<Object> runTogether(int threads, Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                go.await();
                return task.call();
            }));
        }
        go.countDown();
        List<Object> out = new ArrayList<>();
        for (Future<T> f : futures) {
            try {
                out.add(f.get());
            } catch (java.util.concurrent.ExecutionException e) {
                out.add(e.getCause());
            }
        }
        pool.shutdown();
        return out;
    }

    // ---- auth ----------------------------------------------------------------------------------

    @Test
    void apiNeedsAToken() throws Exception {
        mvc.perform(get("/api/players/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/players/me").header("Authorization", "Bearer not-a-jwt")).andExpect(status().isUnauthorized());
    }

    @Test
    void apiDescriptionIsPublished() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/levels/attempts/{attemptId}/finish']").exists());
    }

    @Test
    void sameDeviceLogsIntoSamePlayer() throws Exception {
        String device = UUID.randomUUID().toString();
        String req = "{\"deviceId\":\"" + device + "\"}";
        String a = mvc.perform(post("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content(req))
                .andReturn().getResponse().getContentAsString();
        String b = mvc.perform(post("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content(req))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(a, "$.playerId")).isEqualTo(JsonPath.read(b, "$.playerId"));
    }

    @Test
    void shortDeviceIdIsRejected() throws Exception {
        mvc.perform(post("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content("{\"deviceId\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // ---- level flow ----------------------------------------------------------------------------

    @Test
    void winningALevelPaysOnceEvenWhenTheResultIsSentTwice() throws Exception {
        Login l = login("Ada");
        // Read the profile first so it sits in the Redis cache; the win below must evict it.
        mvc.perform(get("/api/players/me").header("Authorization", "Bearer " + l.token()))
                .andExpect(jsonPath("$.coins").value(0));
        UUID attempt = startViaApi(l, 1);
        clock.advance(Duration.ofMinutes(1));

        String first = finishViaApi(l, attempt, true, 900, 200);
        assertThat((String) JsonPath.read(first, "$.status")).isEqualTo("WON");
        assertThat((Integer) JsonPath.read(first, "$.stars")).isEqualTo(3);
        long paid = ((Number) JsonPath.read(first, "$.coinsAwarded")).longValue();
        assertThat(paid).isEqualTo(10 + 5 * 3 + 20);
        assertThat(coins(l.playerId())).isEqualTo(paid);

        String again = finishViaApi(l, attempt, true, 900, 200);
        assertThat((Boolean) JsonPath.read(again, "$.replayed")).isTrue();
        assertThat(coins(l.playerId())).isEqualTo(paid);

        mvc.perform(get("/api/players/me").header("Authorization", "Bearer " + l.token()))
                .andExpect(jsonPath("$.coins").value(paid))
                .andExpect(jsonPath("$.highestLevel").value(1))
                .andExpect(jsonPath("$.lives").value(5));
    }

    @Test
    void serverRejectsImpossibleOrTooFastResults() throws Exception {
        Login l = login("Bob");
        UUID a = startViaApi(l, 1);
        clock.advance(Duration.ofSeconds(2));
        assertThat(finishViaApi(l, a, true, 500, 422)).contains("TOO_FAST");
        clock.advance(Duration.ofMinutes(1));
        assertThat(finishViaApi(l, a, true, 999_999, 422)).contains("IMPOSSIBLE_SCORE");
        assertThat(coins(l.playerId())).isZero();
    }

    @Test
    void anotherPlayersAttemptIsNotFound() throws Exception {
        Login owner = login("Owner");
        Login other = login("Other");
        UUID a = startViaApi(owner, 1);
        clock.advance(Duration.ofMinutes(1));
        finishViaApi(other, a, true, 500, 404);
    }

    @Test
    void levelsUnlockInOrder() throws Exception {
        Login l = login("Cem");
        mvc.perform(post("/api/levels/3/attempts").header("Authorization", "Bearer " + l.token()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LEVEL_LOCKED"));
    }

    @Test
    void expiredAttemptCannotBeFinished() throws Exception {
        Login l = login("Deniz");
        UUID a = startViaApi(l, 1);
        clock.advance(Duration.ofMinutes(31));
        assertThat(finishViaApi(l, a, true, 500, 409)).contains("ATTEMPT_EXPIRED");
    }

    @Test
    void livesRunOutAndComeBackWithServerTime() throws Exception {
        Login l = login("Ece");
        for (int i = 0; i < 5; i++) {
            UUID a = startViaApi(l, 1);
            finishViaApi(l, a, false, 0, 200);
        }
        mvc.perform(post("/api/levels/1/attempts").header("Authorization", "Bearer " + l.token()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_LIVES"));

        clock.advance(Duration.ofMinutes(30));
        mvc.perform(get("/api/players/me").header("Authorization", "Bearer " + l.token()))
                .andExpect(jsonPath("$.lives").value(1));
        startViaApi(l, 1);
    }

    // ---- concurrency ---------------------------------------------------------------------------

    @Test
    void parallelFinishesOfOneAttemptPayOnce() throws Exception {
        Login l = login("Fatih");
        UUID a = levels.start(l.playerId(), 1).attemptId();
        clock.advance(Duration.ofMinutes(1));

        List<Object> results = runTogether(10, () -> levels.finish(l.playerId(), a, true, 900));

        assertThat(results).allMatch(r -> r instanceof LevelService.Result);
        assertThat(results).filteredOn(r -> !((LevelService.Result) r).replayed()).hasSize(1);
        assertThat(coins(l.playerId())).isEqualTo(45);
    }

    @Test
    void parallelStartsCannotSpendMoreLivesThanThePlayerHas() throws Exception {
        Login l = login("Gul");
        List<Object> results = runTogether(10, () -> levels.start(l.playerId(), 1));

        assertThat(results).filteredOn(r -> r instanceof LevelService.Started).hasSize(5);
        assertThat(results).filteredOn(r -> r instanceof GameException g && g.code().equals("NO_LIVES")).hasSize(5);
    }

    @Test
    void dailyRewardOncePerDayWithStreak() throws Exception {
        Login l = login("Hande");
        List<Object> results = runTogether(8, () -> daily.claim(l.playerId()));
        assertThat(results).allMatch(r -> r instanceof DailyRewardService.Claim);
        assertThat(results).filteredOn(r -> !((DailyRewardService.Claim) r).alreadyClaimed()).hasSize(1);
        assertThat(coins(l.playerId())).isEqualTo(50);

        clock.advance(Duration.ofDays(1));
        assertThat(daily.claim(l.playerId()).streakDays()).isEqualTo(2);
        assertThat(coins(l.playerId())).isEqualTo(50 + 60);
    }

    // ---- leaderboard ---------------------------------------------------------------------------

    void win(Login l, int score) throws Exception {
        UUID a = startViaApi(l, 1);
        clock.advance(Duration.ofMinutes(1));
        finishViaApi(l, a, true, score, 200);
    }

    @Test
    void weeklyLeaderboardRanksPlayersAndSurvivesLosingRedis() throws Exception {
        clock.advance(Duration.ofDays(8)); // a week no other test has written to
        Login low = login("Low");
        Login high = login("High");
        win(low, 300);
        win(high, 900);

        mvc.perform(get("/api/leaderboard/weekly").header("Authorization", "Bearer " + low.token()))
                .andExpect(jsonPath("$[0].displayName").value("High"))
                .andExpect(jsonPath("$[0].score").value(900))
                .andExpect(jsonPath("$[1].displayName").value("Low"));
        mvc.perform(get("/api/leaderboard/weekly/me").header("Authorization", "Bearer " + low.token()))
                .andExpect(jsonPath("$.rank").value(2));

        // Redis loses the board; PostgreSQL still has every score, so it can be rebuilt.
        String week = WeekKey.of(clock.instant());
        redis.delete("lb:weekly:" + week);
        mvc.perform(get("/api/leaderboard/weekly/me").header("Authorization", "Bearer " + low.token()))
                .andExpect(jsonPath("$.rank").doesNotExist());
        sync.rebuild(week);
        mvc.perform(get("/api/leaderboard/weekly/me").header("Authorization", "Bearer " + low.token()))
                .andExpect(jsonPath("$.rank").value(2))
                .andExpect(jsonPath("$.score").value(300));
    }

    @Test
    void rebuildReadsEveryPlayerAcrossPages() {
        clock.advance(Duration.ofDays(8));
        String week = WeekKey.of(clock.instant());
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            UUID id = players.save(new com.bertansezgin.puzzle.player.Player(
                    UUID.randomUUID().toString(), "P" + i, 5, clock.instant())).getId();
            jdbc.update("insert into weekly_score values (?, ?, ?, now())", week, id, i);
            ids.add(id);
        }
        sync.rebuild(week);
        assertThat(redis.opsForZSet().zCard("lb:weekly:" + week)).isEqualTo(200);
        assertThat(redis.opsForZSet().reverseRank("lb:weekly:" + week, ids.get(199).toString())).isZero();
    }

    @Test
    void sqlRankSourceIsOffByDefault() throws Exception {
        Login l = login("Ilke");
        mvc.perform(get("/api/leaderboard/weekly/me?source=sql").header("Authorization", "Bearer " + l.token()))
                .andExpect(status().isNotFound());
    }
}
