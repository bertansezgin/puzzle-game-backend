create table player (
    id                uuid primary key,
    device_id         varchar(64)  not null unique,
    display_name      varchar(32)  not null,
    coins             bigint       not null default 0 check (coins >= 0),
    lives_stored      int          not null,
    lives_updated_at  timestamptz  not null,
    highest_level     int          not null default 0,
    version           bigint       not null default 0,
    created_at        timestamptz  not null
);

create table level_attempt (
    id            uuid primary key,
    player_id     uuid        not null references player (id),
    level         int         not null,
    status        varchar(16) not null,
    started_at    timestamptz not null,
    expires_at    timestamptz not null,
    finished_at   timestamptz,
    score         int,
    stars         int,
    coins_awarded bigint,
    version       bigint      not null default 0
);
create index level_attempt_player_idx on level_attempt (player_id, started_at desc);

create table daily_claim (
    player_id    uuid   not null references player (id),
    claim_date   date   not null,
    streak_days  int    not null,
    coins        bigint not null,
    primary key (player_id, claim_date)
);

-- Source of truth for the weekly leaderboard; Redis holds a sorted-set copy for fast reads.
create table weekly_score (
    week_key    varchar(8)  not null,
    player_id   uuid        not null references player (id),
    score       bigint      not null,
    updated_at  timestamptz not null,
    primary key (week_key, player_id)
);
create index weekly_score_rank_idx on weekly_score (week_key, score desc);
