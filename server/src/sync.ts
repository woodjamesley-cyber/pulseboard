import { query, queryOne } from "./db.ts";
import { decryptSecret, encryptSecret } from "./crypto.ts";
import { addDays, todayIso } from "./http.ts";
import { getAdapter } from "./providers/registry.ts";
import type { Collected, MetricRow, TokenSet } from "./providers/types.ts";

/**
 * Sync engine.
 *
 * Each connection is refreshed from its platform's API and written to `metrics_daily`.
 * Platforms that expose a real per-day analytics endpoint write a row per day. Platforms that only
 * expose lifetime totals (TikTok, Twitch, X, Threads user totals) are snapshotted: the difference
 * between two snapshots becomes a day's increment, and the very first snapshot is stored as a
 * baseline with zero increments plus the cumulative totals in `connections.metadata.lastSnapshot`
 * so the app can show "lifetime" figures without pretending they happened in the selected range.
 */

interface ConnectionRow {
  id: string;
  user_id: string;
  platform: string;
  external_id: string;
  handle: string;
  display_name: string;
  access_token_enc: string | null;
  refresh_token_enc: string | null;
  token_expires_at: string | null;
  metadata: Record<string, any> | null;
  scopes: string[] | null;
  status: string;
}

const SNAPSHOT_FIELDS = [
  "views",
  "videoViews",
  "likes",
  "comments",
  "shares",
  "saves",
  "engagement",
  "impressions",
  "reach",
  "profileViews",
  "watchMinutes",
] as const;

export interface SyncResult {
  connectionId: string;
  platform: string;
  status: "ok" | "error";
  daysWritten: number;
  contentWritten: number;
  notes?: string;
  error?: string;
}

function tokenSet(connection: ConnectionRow): TokenSet {
  const accessToken = decryptSecret(connection.access_token_enc);
  if (!accessToken) throw new Error("Stored access token could not be decrypted. Reconnect this account.");
  return {
    accessToken,
    refreshToken: decryptSecret(connection.refresh_token_enc),
    expiresAt: connection.token_expires_at ? new Date(connection.token_expires_at) : null,
    scopes: connection.scopes ?? [],
  };
}

async function refreshIfNeeded(connection: ConnectionRow): Promise<{ token: TokenSet; refreshed: boolean }> {
  const adapter = getAdapter(connection.platform);
  const current = tokenSet(connection);
  const expiresAt = current.expiresAt?.getTime() ?? Number.POSITIVE_INFINITY;
  if (expiresAt - Date.now() > 120_000) return { token: current, refreshed: false };

  const next = await adapter.refresh(current);
  await query(
    `UPDATE connections
        SET access_token_enc = $2,
            refresh_token_enc = $3,
            token_expires_at = $4,
            scopes = $5,
            updated_at = now()
      WHERE id = $1`,
    [
      connection.id,
      encryptSecret(next.accessToken),
      next.refreshToken ? encryptSecret(next.refreshToken) : connection.refresh_token_enc,
      next.expiresAt ?? null,
      next.scopes ?? connection.scopes ?? [],
    ],
  );
  return { token: { ...next, refreshToken: next.refreshToken ?? current.refreshToken }, refreshed: true };
}

export async function syncConnection(connectionId: string, userId: string): Promise<SyncResult> {
  const connection = await queryOne<ConnectionRow>(
    "SELECT * FROM connections WHERE id = $1 AND user_id = $2",
    [connectionId, userId],
  );
  if (!connection) throw new Error("Connection not found.");

  const run = await queryOne<{ id: string }>(
    "INSERT INTO sync_runs (connection_id, user_id, status) VALUES ($1, $2, 'running') RETURNING id",
    [connectionId, userId],
  );

  const adapter = getAdapter(connection.platform);

  try {
    const { token } = await refreshIfNeeded(connection);
    const to = todayIso();
    const from = addDays(to, -29);

    const collected: Collected = await adapter.collect({
      accessToken: token.accessToken,
      externalId: connection.external_id,
      from,
      to,
      handle: connection.handle,
    });

    let daysWritten = 0;
    let contentWritten = 0;

    if (collected.daily?.length) {
      for (const row of collected.daily) {
        await upsertDaily(connection, row);
        daysWritten += 1;
      }
    }

    if (collected.snapshot) {
      const notes = await applySnapshot(connection, collected.snapshot, to);
      daysWritten += 1;
      if (notes) collected.notes = [collected.notes, notes].filter(Boolean).join(" ");
    }

    for (const item of collected.content ?? []) {
      await upsertContent(connection, item);
      contentWritten += 1;
    }

    await query(
      `UPDATE connections
          SET last_synced_at = now(),
              status = 'CONNECTED',
              last_error = NULL,
              capabilities = $2::jsonb,
              unavailable = $3::jsonb,
              updated_at = now()
        WHERE id = $1`,
      [connection.id, JSON.stringify(adapter.capabilities), JSON.stringify(adapter.unavailable)],
    );

    await evaluateNotifications(connection, adapter.name);

    await query(
      `UPDATE sync_runs SET status = 'ok', metrics_written = $2, finished_at = now() WHERE id = $1`,
      [run?.id ?? null, daysWritten],
    );

    return {
      connectionId: connection.id,
      platform: connection.platform,
      status: "ok",
      daysWritten,
      contentWritten,
      notes: collected.notes,
    };
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    const expired = /reconnect|expired|invalid_grant|401/i.test(message);
    await query(
      `UPDATE connections
          SET status = $2,
              last_error = $3,
              updated_at = now()
        WHERE id = $1`,
      [connection.id, expired ? "EXPIRED" : "ERROR", message.slice(0, 1000)],
    );
    await query(
      `UPDATE sync_runs SET status = 'error', error = $2, finished_at = now() WHERE id = $1`,
      [run?.id ?? null, message.slice(0, 2000)],
    );
    return {
      connectionId: connection.id,
      platform: connection.platform,
      status: "error",
      daysWritten: 0,
      contentWritten: 0,
      error: message,
    };
  }
}

async function upsertDaily(connection: ConnectionRow, row: MetricRow): Promise<void> {
  await query(
    `INSERT INTO metrics_daily (
        connection_id, user_id, platform, day, mode,
        views, video_views, likes, comments, shares, profile_views, engagement,
        reach, impressions, saves, reactions, watch_minutes, avg_view_duration_s, ctr,
        followers, subscribers, followers_delta, subscribers_delta,
        revenue_cents, currency, revenue_source
     ) VALUES ($1,$2,$3,$4,'daily',$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17,$18,$19,$20,$21,$22,$23,$24,$25)
     ON CONFLICT (connection_id, day) DO UPDATE SET
        mode = 'daily',
        views = EXCLUDED.views,
        video_views = EXCLUDED.video_views,
        likes = EXCLUDED.likes,
        comments = EXCLUDED.comments,
        shares = EXCLUDED.shares,
        profile_views = EXCLUDED.profile_views,
        engagement = EXCLUDED.engagement,
        reach = EXCLUDED.reach,
        impressions = EXCLUDED.impressions,
        saves = EXCLUDED.saves,
        reactions = EXCLUDED.reactions,
        watch_minutes = EXCLUDED.watch_minutes,
        avg_view_duration_s = EXCLUDED.avg_view_duration_s,
        ctr = EXCLUDED.ctr,
        followers = COALESCE(EXCLUDED.followers, metrics_daily.followers),
        subscribers = COALESCE(EXCLUDED.subscribers, metrics_daily.subscribers),
        followers_delta = EXCLUDED.followers_delta,
        subscribers_delta = EXCLUDED.subscribers_delta,
        revenue_cents = EXCLUDED.revenue_cents,
        currency = EXCLUDED.currency,
        revenue_source = EXCLUDED.revenue_source,
        captured_at = now()`,
    [
      connection.id,
      connection.user_id,
      connection.platform,
      row.day,
      row.views ?? 0,
      row.videoViews ?? 0,
      row.likes ?? 0,
      row.comments ?? 0,
      row.shares ?? 0,
      row.profileViews ?? 0,
      row.engagement ?? 0,
      row.reach ?? 0,
      row.impressions ?? 0,
      row.saves ?? 0,
      row.reactions ?? 0,
      row.watchMinutes ?? 0,
      row.avgViewDurationS ?? null,
      row.ctr ?? null,
      row.followers ?? null,
      row.subscribers ?? null,
      row.followersDelta ?? 0,
      row.subscribersDelta ?? 0,
      row.revenueCents ?? 0,
      row.currency ?? "USD",
      row.revenueSource ?? "none",
    ],
  );
}

async function applySnapshot(connection: ConnectionRow, snapshot: MetricRow, day: string): Promise<string | null> {
  const metadata = connection.metadata ?? {};
  const previous = metadata.lastSnapshot as Record<string, number> | undefined;

  const current: Record<string, number> = {};
  for (const field of SNAPSHOT_FIELDS) {
    const value = snapshot[field];
    if (typeof value === "number" && Number.isFinite(value)) current[field] = value;
  }
  for (const field of ["followers", "subscribers"] as const) {
    const value = snapshot[field];
    if (typeof value === "number" && Number.isFinite(value)) current[field] = value;
  }

  const isBaseline = !previous;
  const increments: MetricRow = { day };
  for (const field of SNAPSHOT_FIELDS) {
    const now = current[field];
    if (now === undefined) continue;
    const before = previous?.[field];
    const delta = isBaseline ? 0 : Math.max(0, now - (before ?? now));
    (increments as any)[field] = delta;
  }
  increments.followers = snapshot.followers;
  increments.subscribers = snapshot.subscribers;
  increments.revenueCents = snapshot.revenueCents;
  increments.currency = snapshot.currency;

  await query(
    `INSERT INTO metrics_daily (
        connection_id, user_id, platform, day, mode,
        views, video_views, likes, comments, shares, profile_views, engagement,
        reach, impressions, saves, reactions, watch_minutes,
        followers, subscribers, revenue_cents, currency, revenue_source
     ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17,$18,$19,$20,$21,$22)
     ON CONFLICT (connection_id, day) DO UPDATE SET
        mode = EXCLUDED.mode,
        views = metrics_daily.views + EXCLUDED.views,
        video_views = metrics_daily.video_views + EXCLUDED.video_views,
        likes = metrics_daily.likes + EXCLUDED.likes,
        comments = metrics_daily.comments + EXCLUDED.comments,
        shares = metrics_daily.shares + EXCLUDED.shares,
        profile_views = metrics_daily.profile_views + EXCLUDED.profile_views,
        engagement = metrics_daily.engagement + EXCLUDED.engagement,
        reach = metrics_daily.reach + EXCLUDED.reach,
        impressions = metrics_daily.impressions + EXCLUDED.impressions,
        saves = metrics_daily.saves + EXCLUDED.saves,
        reactions = metrics_daily.reactions + EXCLUDED.reactions,
        watch_minutes = metrics_daily.watch_minutes + EXCLUDED.watch_minutes,
        followers = COALESCE(EXCLUDED.followers, metrics_daily.followers),
        subscribers = COALESCE(EXCLUDED.subscribers, metrics_daily.subscribers),
        revenue_cents = metrics_daily.revenue_cents + EXCLUDED.revenue_cents,
        currency = EXCLUDED.currency,
        revenue_source = EXCLUDED.revenue_source,
        captured_at = now()`,
    [
      connection.id,
      connection.user_id,
      connection.platform,
      day,
      isBaseline ? "baseline" : "delta",
      increments.views ?? 0,
      increments.videoViews ?? 0,
      increments.likes ?? 0,
      increments.comments ?? 0,
      increments.shares ?? 0,
      increments.profileViews ?? 0,
      increments.engagement ?? 0,
      increments.reach ?? 0,
      increments.impressions ?? 0,
      increments.saves ?? 0,
      increments.reactions ?? 0,
      increments.watchMinutes ?? 0,
      increments.followers ?? null,
      increments.subscribers ?? null,
      increments.revenueCents ?? 0,
      increments.currency ?? "USD",
      increments.revenueSource ?? "none",
    ],
  );

  await query("UPDATE connections SET metadata = $2::jsonb WHERE id = $1", [
    connection.id,
    JSON.stringify({ ...metadata, lastSnapshot: { ...(previous ?? {}), ...current } }),
  ]);

  return isBaseline
    ? "First sync captured a baseline: this platform only exposes lifetime totals, so daily history starts now."
    : null;
}

async function upsertContent(
  connection: ConnectionRow,
  item: {
    externalId: string;
    title: string;
    thumbnailUrl?: string | null;
    permalink?: string | null;
    kind?: string;
    publishedAt: string;
    views?: number;
    likes?: number;
    comments?: number;
    shares?: number;
    saves?: number;
    durationSeconds?: number | null;
    revenueCents?: number | null;
  },
): Promise<void> {
  const views = item.views ?? 0;
  const interactions = (item.likes ?? 0) + (item.comments ?? 0) + (item.shares ?? 0);
  const rate = views > 0 ? (interactions / views) * 100 : 0;
  await query(
    `INSERT INTO content_items (
        connection_id, user_id, platform, external_id, title, thumbnail_url, permalink, kind,
        published_at, views, likes, comments, shares, saves, engagement_rate, duration_seconds,
        revenue_cents, captured_at
     ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17, now())
     ON CONFLICT (connection_id, external_id) DO UPDATE SET
        title = EXCLUDED.title,
        thumbnail_url = COALESCE(EXCLUDED.thumbnail_url, content_items.thumbnail_url),
        permalink = COALESCE(EXCLUDED.permalink, content_items.permalink),
        published_at = EXCLUDED.published_at,
        views = EXCLUDED.views,
        likes = EXCLUDED.likes,
        comments = EXCLUDED.comments,
        shares = EXCLUDED.shares,
        saves = EXCLUDED.saves,
        engagement_rate = EXCLUDED.engagement_rate,
        duration_seconds = COALESCE(EXCLUDED.duration_seconds, content_items.duration_seconds),
        revenue_cents = COALESCE(EXCLUDED.revenue_cents, content_items.revenue_cents),
        captured_at = now()`,
    [
      connection.id,
      connection.user_id,
      connection.platform,
      item.externalId,
      item.title.slice(0, 500),
      item.thumbnailUrl ?? null,
      item.permalink ?? null,
      item.kind ?? "post",
      item.publishedAt,
      views,
      item.likes ?? 0,
      item.comments ?? 0,
      item.shares ?? 0,
      item.saves ?? 0,
      Math.min(rate, 99999),
      item.durationSeconds ?? null,
      item.revenueCents ?? null,
    ],
  );
}

export async function syncUser(userId: string): Promise<SyncResult[]> {
  const connections = await query<{ id: string }>(
    "SELECT id FROM connections WHERE user_id = $1 AND status <> 'DISCONNECTED' ORDER BY created_at",
    [userId],
  );
  const results: SyncResult[] = [];
  for (const connection of connections) {
    results.push(await syncConnection(connection.id, userId));
  }
  return results;
}

export async function syncAllConnections(): Promise<void> {
  const connections = await query<{ id: string; user_id: string }>(
    `SELECT id, user_id FROM connections
      WHERE status <> 'DISCONNECTED'
        AND (last_synced_at IS NULL OR last_synced_at < now() - INTERVAL '15 minutes')
      ORDER BY last_synced_at NULLS FIRST
      LIMIT 200`,
  );
  for (const connection of connections) {
    try {
      await syncConnection(connection.id, connection.user_id);
    } catch (error) {
      console.error(`[sync] ${connection.id} failed:`, error);
    }
  }
}

/** Notification generation keeps to what the data proves: no invented milestones or revenue. */
async function evaluateNotifications(connection: ConnectionRow, platformName: string): Promise<void> {
  const settings = await queryOne<{
    push_enabled: boolean;
    milestones: boolean;
    spikes: boolean;
    revenue: boolean;
    content_performance: boolean;
    unusual_engagement: boolean;
    quiet_hours_enabled: boolean;
    quiet_start: number;
    quiet_end: number;
    follower_milestone_step: number;
    views_spike_percent: number;
  }>(
    `INSERT INTO notification_settings (user_id) VALUES ($1)
     ON CONFLICT (user_id) DO UPDATE SET user_id = EXCLUDED.user_id
     RETURNING *`,
    [connection.user_id],
  );
  if (!settings || !settings.push_enabled) return;

  const hour = new Date().getHours();
  const quiet =
    settings.quiet_hours_enabled &&
    (settings.quiet_start <= settings.quiet_end
      ? hour >= settings.quiet_start && hour < settings.quiet_end
      : hour >= settings.quiet_start || hour < settings.quiet_end);
  if (quiet) return;

  const today = todayIso();

  if (settings.milestones) {
    const latest = await queryOne<{ followers: string }>(
      `SELECT followers FROM metrics_daily
        WHERE connection_id = $1 AND followers > 0
        ORDER BY day DESC LIMIT 1`,
      [connection.id],
    );
    const followers = Number(latest?.followers ?? 0);
    const step = Math.max(100, settings.follower_milestone_step);
    if (followers >= step) {
      const bucket = Math.floor(followers / step) * step;
      if (bucket > 0) {
        await insertNotification(
          connection.user_id,
          "milestone",
          `${formatNumber(bucket)} followers on ${platformName}`,
          `${connection.display_name || connection.handle} just passed ${formatNumber(bucket)} followers.`,
          `milestone:${connection.id}:${bucket}`,
        );
      }
    }
  }

  if (settings.spikes) {
    const rows = await query<{ day: string; views: string }>(
      `SELECT to_char(day,'YYYY-MM-DD') AS day, views FROM metrics_daily
        WHERE connection_id = $1 AND day <= $2::date ORDER BY day DESC LIMIT 8`,
      [connection.id, today],
    );
    const latest = rows[0];
    const baseline = rows.slice(1, 8);
    if (latest && baseline.length >= 3) {
      const average = baseline.reduce((sum, row) => sum + Number(row.views), 0) / baseline.length;
      const current = Number(latest.views);
      if (average > 0 && current >= average * (1 + settings.views_spike_percent / 100)) {
        const percent = Math.round(((current - average) / average) * 100);
        await insertNotification(
          connection.user_id,
          "spike",
          `${platformName} views up ${percent}%`,
          `${connection.display_name || connection.handle} is running ${percent}% above its recent daily average.`,
          `spike:${connection.id}:${latest.day}`,
        );
      }
    }
  }

  if (settings.revenue) {
    const revenue = await queryOne<{ cents: string }>(
      `SELECT revenue_cents AS cents FROM metrics_daily
        WHERE connection_id = $1 AND day = $2::date AND revenue_cents > 0`,
      [connection.id, today],
    );
    if (revenue && Number(revenue.cents) > 0) {
      await insertNotification(
        connection.user_id,
        "revenue",
        `New ${platformName} earnings`,
        `${platformName} reported ${(Number(revenue.cents) / 100).toFixed(2)} USD of estimated earnings for today.`,
        `revenue:${connection.id}:${today}`,
      );
    }
  }

  if (settings.content_performance) {
    const top = await queryOne<{ title: string; engagement_rate: string; views: string; id: string }>(
      `SELECT id, title, engagement_rate, views FROM content_items
        WHERE connection_id = $1 AND published_at >= now() - INTERVAL '3 days'
          AND views >= 1000 AND engagement_rate >= 8
        ORDER BY engagement_rate DESC LIMIT 1`,
      [connection.id],
    );
    if (top) {
      await insertNotification(
        connection.user_id,
        "content",
        `Top post on ${platformName}`,
        `"${top.title.slice(0, 60)}" is engaging at ${Number(top.engagement_rate).toFixed(1)}%.`,
        `content:${top.id}:${Math.round(Number(top.engagement_rate))}`,
      );
    }
  }
}

async function insertNotification(
  userId: string,
  type: string,
  title: string,
  body: string,
  dedupeKey: string,
): Promise<void> {
  await query(
    `INSERT INTO notifications (user_id, type, title, body, dedupe_key)
     VALUES ($1,$2,$3,$4,$5)
     ON CONFLICT (user_id, dedupe_key) DO NOTHING`,
    [userId, type, title, body.slice(0, 300), dedupeKey],
  );
}

function formatNumber(value: number): string {
  return value.toLocaleString("en-US");
}
