-- Fills the current ISO week with N players and random weekly scores, for the load test.
-- Usage: psql -v n=1000000 -v week="'2026-W51'" -f seed.sql
insert into player (id, device_id, display_name, coins, lives_stored, lives_updated_at, highest_level, version, created_at)
select gen_random_uuid(), 'loadtest-device-' || lpad(g::text, 8, '0'), 'Bot' || g, 0, 5, now(), 0, 0, now()
from generate_series(1, :n) g
on conflict (device_id) do nothing;

insert into weekly_score (week_key, player_id, score, updated_at)
select :week, p.id, (random() * 50000)::bigint, now()
from player p where p.device_id like 'loadtest-device-%'
on conflict (week_key, player_id) do nothing;

analyze weekly_score;
