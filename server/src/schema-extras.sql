-- Additions needed by the OAuth flow and the sync layer (idempotent, safe to re-run).
CREATE TABLE IF NOT EXISTS oauth_states (
    state         TEXT PRIMARY KEY,
    user_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform      TEXT NOT NULL,
    code_verifier TEXT,
    redirect_uri  TEXT NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX IF NOT EXISTS oauth_states_expiry_idx ON oauth_states(expires_at);

-- 'daily' rows come from a platform analytics endpoint; 'baseline' marks the first cumulative
-- snapshot captured for an account; 'delta' is the observed change between two snapshots.
ALTER TABLE metrics_daily ADD COLUMN IF NOT EXISTS mode TEXT NOT NULL DEFAULT 'daily';
ALTER TABLE metrics_daily ADD COLUMN IF NOT EXISTS followers_delta BIGINT NOT NULL DEFAULT 0;
ALTER TABLE metrics_daily ADD COLUMN IF NOT EXISTS subscribers_delta BIGINT NOT NULL DEFAULT 0;

-- Bumped on logout/password reset so outstanding JWTs are rejected immediately.
ALTER TABLE users ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS metrics_connection_day_idx ON metrics_daily(connection_id, day);
CREATE INDEX IF NOT EXISTS content_connection_idx ON content_items(connection_id);
