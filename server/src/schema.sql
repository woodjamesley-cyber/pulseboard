-- Pulseboard database schema (Postgres 14+)
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE TABLE IF NOT EXISTS users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           TEXT NOT NULL UNIQUE,
    password_hash   TEXT NOT NULL,
    display_name    TEXT NOT NULL,
    avatar_url      TEXT,
    theme           TEXT NOT NULL DEFAULT 'dark',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS sessions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    refresh_token_hash  TEXT NOT NULL UNIQUE,
    user_agent          TEXT,
    expires_at          TIMESTAMPTZ NOT NULL,
    revoked_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS sessions_user_idx ON sessions(user_id);

CREATE TABLE IF NOT EXISTS password_resets (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code_hash   TEXT NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS password_resets_user_idx ON password_resets(user_id);

CREATE TABLE IF NOT EXISTS connections (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform          TEXT NOT NULL,
    external_id       TEXT NOT NULL,
    handle            TEXT NOT NULL DEFAULT '',
    display_name      TEXT NOT NULL DEFAULT '',
    avatar_url        TEXT,
    status            TEXT NOT NULL DEFAULT 'CONNECTED',
    scopes            TEXT[] NOT NULL DEFAULT '{}',
    access_token_enc  TEXT,
    refresh_token_enc TEXT,
    token_expires_at  TIMESTAMPTZ,
    capabilities      JSONB NOT NULL DEFAULT '[]'::jsonb,
    unavailable       JSONB NOT NULL DEFAULT '[]'::jsonb,
    metadata          JSONB NOT NULL DEFAULT '{}'::jsonb,
    last_synced_at    TIMESTAMPTZ,
    last_error        TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, platform, external_id)
);
CREATE INDEX IF NOT EXISTS connections_user_idx ON connections(user_id);
CREATE INDEX IF NOT EXISTS connections_platform_idx ON connections(platform);

CREATE TABLE IF NOT EXISTS metrics_daily (
    id              BIGSERIAL PRIMARY KEY,
    connection_id   UUID NOT NULL REFERENCES connections(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform        TEXT NOT NULL,
    day             DATE NOT NULL,
    views           BIGINT NOT NULL DEFAULT 0,
    video_views     BIGINT NOT NULL DEFAULT 0,
    likes           BIGINT NOT NULL DEFAULT 0,
    comments        BIGINT NOT NULL DEFAULT 0,
    shares          BIGINT NOT NULL DEFAULT 0,
    followers       BIGINT NOT NULL DEFAULT 0,
    subscribers     BIGINT NOT NULL DEFAULT 0,
    profile_views   BIGINT NOT NULL DEFAULT 0,
    engagement      BIGINT NOT NULL DEFAULT 0,
    reach           BIGINT NOT NULL DEFAULT 0,
    impressions     BIGINT NOT NULL DEFAULT 0,
    saves           BIGINT NOT NULL DEFAULT 0,
    reactions       BIGINT NOT NULL DEFAULT 0,
    watch_minutes   BIGINT NOT NULL DEFAULT 0,
    avg_view_duration_s NUMERIC(10, 2),
    ctr             NUMERIC(8, 2),
    revenue_cents   BIGINT NOT NULL DEFAULT 0,
    currency        TEXT NOT NULL DEFAULT 'USD',
    revenue_source  TEXT NOT NULL DEFAULT 'none',
    captured_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (connection_id, day)
);
CREATE INDEX IF NOT EXISTS metrics_user_day_idx ON metrics_daily(user_id, day);
CREATE INDEX IF NOT EXISTS metrics_platform_day_idx ON metrics_daily(platform, day);

CREATE TABLE IF NOT EXISTS content_items (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id   UUID NOT NULL REFERENCES connections(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform        TEXT NOT NULL,
    external_id     TEXT NOT NULL,
    title           TEXT NOT NULL DEFAULT '',
    thumbnail_url   TEXT,
    permalink       TEXT,
    kind            TEXT NOT NULL DEFAULT 'post',
    published_at    TIMESTAMPTZ NOT NULL,
    views           BIGINT NOT NULL DEFAULT 0,
    likes           BIGINT NOT NULL DEFAULT 0,
    comments        BIGINT NOT NULL DEFAULT 0,
    shares          BIGINT NOT NULL DEFAULT 0,
    saves           BIGINT NOT NULL DEFAULT 0,
    engagement_rate NUMERIC(8, 3) NOT NULL DEFAULT 0,
    duration_seconds INTEGER,
    revenue_cents   BIGINT,
    captured_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (connection_id, external_id)
);
CREATE INDEX IF NOT EXISTS content_user_idx ON content_items(user_id);
CREATE INDEX IF NOT EXISTS content_published_idx ON content_items(published_at DESC);

CREATE TABLE IF NOT EXISTS sync_runs (
    id             BIGSERIAL PRIMARY KEY,
    connection_id  UUID NOT NULL REFERENCES connections(id) ON DELETE CASCADE,
    user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status         TEXT NOT NULL,
    metrics_written INTEGER NOT NULL DEFAULT 0,
    error          TEXT,
    started_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at    TIMESTAMPTZ
);
CREATE INDEX IF NOT EXISTS sync_runs_connection_idx ON sync_runs(connection_id, started_at DESC);

CREATE TABLE IF NOT EXISTS notification_settings (
    user_id             UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    push_enabled        BOOLEAN NOT NULL DEFAULT TRUE,
    milestones          BOOLEAN NOT NULL DEFAULT TRUE,
    spikes              BOOLEAN NOT NULL DEFAULT TRUE,
    revenue             BOOLEAN NOT NULL DEFAULT TRUE,
    content_performance BOOLEAN NOT NULL DEFAULT TRUE,
    unusual_engagement  BOOLEAN NOT NULL DEFAULT TRUE,
    quiet_hours_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    quiet_start         INTEGER NOT NULL DEFAULT 22,
    quiet_end           INTEGER NOT NULL DEFAULT 8,
    follower_milestone_step INTEGER NOT NULL DEFAULT 1000,
    views_spike_percent INTEGER NOT NULL DEFAULT 50,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS notifications (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        TEXT NOT NULL,
    title       TEXT NOT NULL,
    body        TEXT NOT NULL,
    dedupe_key  TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at     TIMESTAMPTZ,
    UNIQUE (user_id, dedupe_key)
);
CREATE INDEX IF NOT EXISTS notifications_user_idx ON notifications(user_id, created_at DESC);
