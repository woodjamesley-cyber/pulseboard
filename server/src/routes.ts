import type { FastifyInstance, FastifyReply, FastifyRequest } from "fastify";
import bcrypt from "bcryptjs";
import { z } from "zod";
import { env } from "./env.ts";
import { query, queryOne } from "./db.ts";
import { randomCode, randomToken, sha256 } from "./crypto.ts";
import {
  badRequest,
  conflict,
  HttpError,
  notFound,
  parseRange,
  platformUnavailable,
  toCsv,
  unauthorized,
  zodMessage,
} from "./http.ts";
import { createRefreshToken, requireUser, rotateRefreshToken, signAccessToken } from "./auth.ts";
import { getAdapter, platformCatalogue } from "./providers/registry.ts";
import { decryptSecret, encryptSecret, pkcePair } from "./crypto.ts";
import {
  buildInsights,
  buildOverview,
  buildPlatformAnalytics,
  buildRevenue,
  buildTimeseries,
  buildTopContent,
  lastSyncedAt,
} from "./analytics.ts";
import { syncConnection, syncUser } from "./sync.ts";
import type { ConnectionRowLike } from "./types-internal.ts";

const registerSchema = z.object({
  email: z.string().email().max(254),
  password: z.string().min(8, "Use at least 8 characters").max(200),
  displayName: z.string().trim().min(2, "Tell us your name").max(60),
});

const loginSchema = z.object({
  email: z.string().email().max(254),
  password: z.string().min(1).max(200),
});

const refreshSchema = z.object({ refreshToken: z.string().min(10).max(500) });
const forgotSchema = z.object({ email: z.string().email() });
// Development reset codes are six digits; production tokens are 43 characters. Both are accepted.
const resetSchema = z.object({ token: z.string().min(6).max(500), password: z.string().min(8).max(200) });
const avatarSchema = z.object({
  imageBase64: z.string().min(50).max(4_000_000),
  mimeType: z.enum(["image/png", "image/jpeg", "image/webp"]),
});
const profileSchema = z.object({
  displayName: z.string().trim().min(2).max(60).optional(),
  theme: z.enum(["dark", "light", "system"]).optional(),
});
const markReadSchema = z.object({ ids: z.array(z.string().uuid()).default([]), all: z.boolean().default(false) });
const notificationSettingsSchema = z.object({
  pushEnabled: z.boolean(),
  milestones: z.boolean(),
  spikes: z.boolean(),
  revenue: z.boolean(),
  contentPerformance: z.boolean(),
  unusualEngagement: z.boolean(),
  quietHoursEnabled: z.boolean(),
  quietStart: z.number().int().min(0).max(23),
  quietEnd: z.number().int().min(0).max(23),
  followerMilestoneStep: z.number().int().min(100).max(10_000_000),
  viewsSpikePercent: z.number().int().min(10).max(1000),
});

interface UserRecord {
  id: string;
  email: string;
  display_name: string;
  avatar_url: string | null;
  theme: string;
  created_at: string;
  token_version: number;
}

function userDto(user: UserRecord) {
  return {
    id: user.id,
    email: user.email,
    displayName: user.display_name,
    avatarUrl: user.avatar_url,
    theme: user.theme,
    createdAt: new Date(user.created_at).toISOString(),
  };
}

function connectionDto(row: ConnectionRowLike) {
  return {
    id: row.id,
    platform: row.platform,
    handle: row.handle,
    displayName: row.display_name,
    avatarUrl: row.avatar_url,
    status: row.status,
    scopes: row.scopes ?? [],
    lastSyncedAt: row.last_synced_at ? new Date(row.last_synced_at).toISOString() : null,
    connectedAt: row.created_at ? new Date(row.created_at).toISOString() : null,
    tokenExpiresAt: row.token_expires_at ? new Date(row.token_expires_at).toISOString() : null,
    lastError: row.last_error,
    metricDays: Number(row.metric_days ?? 0),
    capabilities: (row.capabilities as string[]) ?? [],
    unavailable: (row.unavailable as { metric: string; reason: string }[]) ?? [],
    followerCount: row.follower_count === null || row.follower_count === undefined ? null : Number(row.follower_count),
  };
}

async function issueSession(
  user: UserRecord,
  userAgent: string | undefined,
): Promise<{ accessToken: string; refreshToken: string; expiresIn: number; user: ReturnType<typeof userDto> }> {
  const accessToken = signAccessToken(user);
  const refresh = await createRefreshToken(user.id, userAgent);
  return {
    accessToken,
    refreshToken: refresh.token,
    expiresIn: env.accessTokenTtlSeconds,
    user: userDto(user),
  };
}

async function loadUser(userId: string): Promise<UserRecord> {
  const user = await queryOne<UserRecord>("SELECT * FROM users WHERE id = $1", [userId]);
  if (!user) throw unauthorized();
  return user;
}

export async function registerRoutes(app: FastifyInstance): Promise<void> {
  // ---------------------------------------------------------------- health
  app.get("/health", async () => ({ ok: true, service: "pulseboard-api", time: new Date().toISOString() }));

  // ---------------------------------------------------------------- account
  app.post("/v1/auth/register", { config: { rateLimit: { max: 10, timeWindow: "1 minute" } } }, async (request, reply) => {
    const body = registerSchema.parse(request.body);
    const email = body.email.toLowerCase();
    const existing = await queryOne("SELECT id FROM users WHERE email = $1", [email]);
    if (existing) throw conflict("An account with this email already exists.");
    const passwordHash = await bcrypt.hash(body.password, 12);
    const user = await queryOne<UserRecord>(
      `INSERT INTO users (email, password_hash, display_name) VALUES ($1,$2,$3) RETURNING *`,
      [email, passwordHash, body.displayName],
    );
    if (!user) throw new HttpError(500, "internal_error", "Could not create the account.");
    await query(
      `INSERT INTO notification_settings (user_id) VALUES ($1) ON CONFLICT (user_id) DO NOTHING`,
      [user.id],
    );
    const session = await issueSession(user, request.headers["user-agent"]);
    return reply.code(201).send(session);
  });

  app.post("/v1/auth/login", { config: { rateLimit: { max: 20, timeWindow: "1 minute" } } }, async (request) => {
    const body = loginSchema.parse(request.body);
    const user = await queryOne<UserRecord & { password_hash: string }>(
      "SELECT * FROM users WHERE email = $1",
      [body.email.toLowerCase()],
    );
    const valid = user ? await bcrypt.compare(body.password, user.password_hash) : false;
    if (!user || !valid) throw unauthorized("Email or password is incorrect.");
    return issueSession(user, request.headers["user-agent"]);
  });

  app.post("/v1/auth/refresh", async (request) => {
    const body = refreshSchema.parse(request.body);
    const rotated = await rotateRefreshToken(body.refreshToken, request.headers["user-agent"]);
    const user = await loadUser(rotated.userId);
    return {
      accessToken: signAccessToken(user),
      refreshToken: rotated.token,
      expiresIn: env.accessTokenTtlSeconds,
      user: userDto(user),
    };
  });

  app.post("/v1/auth/logout", { preHandler: requireUser }, async (request) => {
    await query("UPDATE sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL", [
      request.user.id,
    ]);
    // Invalidate access tokens that are already in the wild, not just the refresh tokens.
    await query("UPDATE users SET token_version = token_version + 1 WHERE id = $1", [request.user.id]);
    return { ok: true };
  });

  app.post("/v1/auth/password/forgot", { config: { rateLimit: { max: 6, timeWindow: "1 minute" } } }, async (request) => {
    const body = forgotSchema.parse(request.body);
    const user = await queryOne<UserRecord>("SELECT * FROM users WHERE email = $1", [body.email.toLowerCase()]);
    // Always the same answer so the endpoint cannot be used to discover registered emails.
    if (!user) {
      return { ok: true, message: "If that email has an account, a reset code is on its way." };
    }
    const token = env.devReturnResetCode ? randomCode(6) : randomToken(32);
    await query(
      `INSERT INTO password_resets (user_id, code_hash, expires_at) VALUES ($1,$2, now() + INTERVAL '20 minutes')`,
      [user.id, sha256(token)],
    );
    if (!env.devReturnResetCode) {
      console.log(`[mail] password reset for ${user.email} (configure MAIL_* to deliver it)`);
    }
    return {
      ok: true,
      message: "Reset code created. It expires in 20 minutes.",
      ...(env.devReturnResetCode ? { resetToken: token } : {}),
    };
  });

  app.post("/v1/auth/password/reset", { config: { rateLimit: { max: 10, timeWindow: "1 minute" } } }, async (request) => {
    const body = resetSchema.parse(request.body);
    const hash = sha256(body.token);
    const reset = await queryOne<{ id: string; user_id: string }>(
      `SELECT id, user_id FROM password_resets
        WHERE code_hash = $1 AND used_at IS NULL AND expires_at > now()
        ORDER BY created_at DESC LIMIT 1`,
      [hash],
    );
    if (!reset) throw badRequest("That reset code is invalid or has expired.");
    const passwordHash = await bcrypt.hash(body.password, 12);
    await query(
      "UPDATE users SET password_hash = $2, token_version = token_version + 1, updated_at = now() WHERE id = $1",
      [reset.user_id, passwordHash],
    );
    await query("UPDATE password_resets SET used_at = now() WHERE id = $1", [reset.id]);
    await query("UPDATE sessions SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL", [
      reset.user_id,
    ]);
    return { ok: true, message: "Password updated. Sign in with your new password." };
  });

  app.get("/v1/me", { preHandler: requireUser }, async (request) => userDto(await loadUser(request.user.id)));

  app.patch("/v1/me", { preHandler: requireUser }, async (request) => {
    const body = profileSchema.parse(request.body);
    const user = await queryOne<UserRecord>(
      `UPDATE users SET
          display_name = COALESCE($2, display_name),
          theme = COALESCE($3, theme),
          updated_at = now()
        WHERE id = $1 RETURNING *`,
      [request.user.id, body.displayName ?? null, body.theme ?? null],
    );
    if (!user) throw unauthorized();
    return userDto(user);
  });

  app.post("/v1/me/avatar", { preHandler: requireUser }, async (request) => {
    const body = avatarSchema.parse(request.body);
    const bytes = Buffer.from(body.imageBase64, "base64");
    if (bytes.length === 0 || bytes.length > 2_500_000) {
      throw badRequest("Choose an image smaller than 2.5 MB.");
    }
    const dataUrl = `data:${body.mimeType};base64,${body.imageBase64}`;
    const user = await queryOne<UserRecord>(
      "UPDATE users SET avatar_url = $2, updated_at = now() WHERE id = $1 RETURNING *",
      [request.user.id, dataUrl],
    );
    if (!user) throw unauthorized();
    return userDto(user);
  });

  // ---------------------------------------------------------------- platforms
  app.get("/v1/platforms", { preHandler: requireUser }, async () => platformCatalogue());

  app.get("/v1/connections", { preHandler: requireUser }, async (request) => {
    const rows = await query<ConnectionRowLike>(
      `SELECT c.*,
              (SELECT COUNT(*)::int FROM metrics_daily m WHERE m.connection_id = c.id) AS metric_days,
              (SELECT followers FROM metrics_daily m
                WHERE m.connection_id = c.id AND followers > 0
                ORDER BY day DESC LIMIT 1) AS follower_count
         FROM connections c
        WHERE c.user_id = $1
        ORDER BY c.created_at DESC`,
      [request.user.id],
    );
    return rows.map(connectionDto);
  });

  app.post("/v1/connections/:id/sync", { preHandler: requireUser }, async (request) => {
    const { id } = request.params as { id: string };
    const result = await syncConnection(id, request.user.id);
    if (result.status === "error") {
      throw platformUnavailable(result.error ?? "Sync failed.", { connectionId: id });
    }
    const row = await queryOne<ConnectionRowLike>(
      `SELECT c.*,
              (SELECT COUNT(*)::int FROM metrics_daily m WHERE m.connection_id = c.id) AS metric_days,
              (SELECT followers FROM metrics_daily m
                WHERE m.connection_id = c.id AND followers > 0
                ORDER BY day DESC LIMIT 1) AS follower_count
         FROM connections c WHERE c.id = $1 AND c.user_id = $2`,
      [id, request.user.id],
    );
    if (!row) throw notFound("Connection not found.");
    return connectionDto(row);
  });

  app.delete("/v1/connections/:id", { preHandler: requireUser }, async (request) => {
    const { id } = request.params as { id: string };
    const deleted = await queryOne(
      "DELETE FROM connections WHERE id = $1 AND user_id = $2 RETURNING id",
      [id, request.user.id],
    );
    if (!deleted) throw notFound("Connection not found.");
    return { ok: true };
  });

  // ---------------------------------------------------------------- oauth
  app.get("/v1/oauth/:platform/start", { preHandler: requireUser }, async (request) => {
    const { platform } = request.params as { platform: string };
    const adapter = getAdapter(platform);
    if (!adapter.configured) {
      throw new HttpError(503, "integration_not_configured", `${adapter.name} is not configured on this server yet.`, {
        requiredEnv: adapter.requiredEnv,
        setupDocsUrl: adapter.setupDocsUrl,
      });
    }
    const state = randomToken(24);
    const redirectUri = `${env.publicBaseUrl}/v1/oauth/callback`;
    const needsPkce = platform === "x";
    const pkce = needsPkce ? pkcePair() : null;

    await query(
      `INSERT INTO oauth_states (state, user_id, platform, code_verifier, redirect_uri, expires_at)
       VALUES ($1,$2,$3,$4,$5, now() + INTERVAL '10 minutes')`,
      [state, request.user.id, platform, pkce?.verifier ?? null, redirectUri],
    );
    // Opportunistic cleanup of abandoned states.
    await query("DELETE FROM oauth_states WHERE expires_at < now()");

    const authorizeUrl = adapter.authorizeUrl({
      state,
      redirectUri,
      codeChallenge: pkce?.challenge,
    });
    return {
      authorizeUrl,
      state,
      expiresAt: new Date(Date.now() + 10 * 60_000).toISOString(),
    };
  });

  /**
   * Provider redirect target. The code is exchanged server-side so client secrets and platform
   * tokens never touch the Android app; the browser is then sent back to the app's deep link.
   */
  app.get("/v1/oauth/callback", async (request, reply) => {
    const params = request.query as Record<string, string | undefined>;
    const deepLink = (status: string, extra: Record<string, string> = {}) => {
      const search = new URLSearchParams({ status, ...extra });
      return `${env.appRedirectUri}?${search.toString()}`;
    };

    if (params.error) {
      return reply.redirect(deepLink("error", { message: params.error_description ?? params.error }));
    }
    if (!params.code || !params.state) {
      return reply.redirect(deepLink("error", { message: "Missing authorisation code." }));
    }

    const stateRow = await queryOne<{
      state: string;
      user_id: string;
      platform: string;
      code_verifier: string | null;
      redirect_uri: string;
      expires_at: string;
    }>("SELECT * FROM oauth_states WHERE state = $1", [params.state]);
    if (!stateRow || Date.parse(stateRow.expires_at) < Date.now()) {
      return reply.redirect(deepLink("error", { message: "This connection link expired. Start again from the app." }));
    }
    await query("DELETE FROM oauth_states WHERE state = $1", [params.state]);

    const adapter = getAdapter(stateRow.platform);
    try {
      if (!adapter.configured) {
        throw new HttpError(503, "integration_not_configured", `${adapter.name} is not configured on this server.`);
      }
      const tokens = await adapter.exchangeCode({
        code: params.code,
        redirectUri: stateRow.redirect_uri,
        codeVerifier: stateRow.code_verifier,
      });
      const profile = await adapter.profile(tokens);
      const connection = await queryOne<{ id: string }>(
        `INSERT INTO connections (
            user_id, platform, external_id, handle, display_name, avatar_url, status, scopes,
            access_token_enc, refresh_token_enc, token_expires_at, capabilities, unavailable, metadata
         ) VALUES ($1,$2,$3,$4,$5,$6,'CONNECTED',$7,$8,$9,$10,$11::jsonb,$12::jsonb,$13::jsonb)
         ON CONFLICT (user_id, platform, external_id) DO UPDATE SET
            handle = EXCLUDED.handle,
            display_name = EXCLUDED.display_name,
            avatar_url = COALESCE(EXCLUDED.avatar_url, connections.avatar_url),
            status = 'CONNECTED',
            scopes = EXCLUDED.scopes,
            access_token_enc = EXCLUDED.access_token_enc,
            refresh_token_enc = COALESCE(EXCLUDED.refresh_token_enc, connections.refresh_token_enc),
            token_expires_at = EXCLUDED.token_expires_at,
            last_error = NULL,
            updated_at = now()
         RETURNING id`,
        [
          stateRow.user_id,
          adapter.id,
          profile.externalId,
          profile.handle,
          profile.displayName,
          profile.avatarUrl ?? null,
          tokens.scopes ?? adapter.scopes,
          encryptSecret(tokens.accessToken),
          tokens.refreshToken ? encryptSecret(tokens.refreshToken) : null,
          tokens.expiresAt ?? null,
          JSON.stringify(adapter.capabilities),
          JSON.stringify(adapter.unavailable),
          JSON.stringify(profile.metadata ?? {}),
        ],
      );
      if (connection) {
        // First sync runs immediately so the dashboard has data as soon as the browser returns.
        await syncConnection(connection.id, stateRow.user_id).catch((error) => {
          console.error("[oauth] first sync failed", error);
        });
      }
      return reply.redirect(deepLink("connected", { platform: adapter.id }));
    } catch (error) {
      const message = error instanceof Error ? error.message : "Connection failed.";
      console.error("[oauth] callback failed", message);
      return reply.redirect(deepLink("error", { platform: stateRow.platform, message: message.slice(0, 300) }));
    }
  });

  app.post("/v1/connections/:id/resync-token", { preHandler: requireUser }, async (request) => {
    const { id } = request.params as { id: string };
    const row = await queryOne<{ id: string; access_token_enc: string | null }>(
      "SELECT id, access_token_enc FROM connections WHERE id = $1 AND user_id = $2",
      [id, request.user.id],
    );
    if (!row) throw notFound("Connection not found.");
    if (!decryptSecret(row.access_token_enc)) {
      return { ok: false, message: "No stored token. Reconnect the account." };
    }
    const result = await syncConnection(id, request.user.id);
    return { ok: result.status === "ok", message: result.error ?? result.notes ?? null };
  });

  // ---------------------------------------------------------------- analytics
  app.get("/v1/analytics/overview", { preHandler: requireUser }, async (request) => {
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    const platforms = params.platforms ? params.platforms.split(",").filter(Boolean) : null;
    return buildOverview(request.user.id, range.from, range.to, range.previousFrom, range.previousTo, platforms);
  });

  app.get("/v1/analytics/timeseries", { preHandler: requireUser }, async (request) => {
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    const metric = params.metric ?? "views";
    const granularity = params.granularity ?? (range.days > 120 ? "month" : range.days > 31 ? "week" : "day");
    const platforms = params.platforms ? params.platforms.split(",").filter(Boolean) : null;
    const split = params.split === "platform";
    const result = await buildTimeseries(request.user.id, metric, range.from, range.to, granularity, platforms, split);
    return {
      metric,
      granularity,
      series: result.series,
      hasData: result.series.some((series) => series.points.length > 0),
      unit: result.unit,
    };
  });

  app.get("/v1/analytics/platforms/:platform", { preHandler: requireUser }, async (request) => {
    const { platform } = request.params as { platform: string };
    getAdapter(platform);
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    return buildPlatformAnalytics(
      request.user.id,
      platform,
      range.from,
      range.to,
      range.previousFrom,
      range.previousTo,
    );
  });

  app.get("/v1/content/top", { preHandler: requireUser }, async (request) => {
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    const items = await buildTopContent(
      request.user.id,
      range.from,
      range.to,
      params.sort ?? "views",
      params.platform ?? null,
      Number(params.limit ?? 20),
    );
    return { items, sort: params.sort ?? "views", hasData: items.length > 0 };
  });

  app.get("/v1/revenue", { preHandler: requireUser }, async (request) => {
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    return buildRevenue(request.user.id, range.from, range.to);
  });

  app.get("/v1/insights", { preHandler: requireUser }, async (request) => {
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    return buildInsights(request.user.id, range.from, range.to);
  });

  // ---------------------------------------------------------------- notifications
  app.get("/v1/notifications", { preHandler: requireUser }, async (request) => {
    const params = request.query as Record<string, string | undefined>;
    const limit = Math.min(Math.max(Number(params.limit ?? 30), 1), 100);
    const rows = await query<{
      id: string;
      type: string;
      title: string;
      body: string;
      created_at: string;
      read_at: string | null;
    }>(
      `SELECT id, type, title, body, created_at, read_at FROM notifications
        WHERE user_id = $1 ORDER BY created_at DESC LIMIT $2`,
      [request.user.id, limit],
    );
    const unread = await queryOne<{ count: string }>(
      "SELECT COUNT(*)::text AS count FROM notifications WHERE user_id = $1 AND read_at IS NULL",
      [request.user.id],
    );
    return {
      items: rows.map((row) => ({
        id: row.id,
        type: row.type,
        title: row.title,
        body: row.body,
        createdAt: new Date(row.created_at).toISOString(),
        read: Boolean(row.read_at),
      })),
      unread: Number(unread?.count ?? 0),
    };
  });

  app.post("/v1/notifications/read", { preHandler: requireUser }, async (request) => {
    const body = markReadSchema.parse(request.body);
    if (body.all) {
      await query("UPDATE notifications SET read_at = now() WHERE user_id = $1 AND read_at IS NULL", [
        request.user.id,
      ]);
    } else if (body.ids.length > 0) {
      await query(
        "UPDATE notifications SET read_at = now() WHERE user_id = $1 AND id = ANY($2::uuid[]) AND read_at IS NULL",
        [request.user.id, body.ids],
      );
    }
    return { ok: true };
  });

  app.get("/v1/notifications/settings", { preHandler: requireUser }, async (request) => {
    const row = await queryOne<Record<string, any>>(
      `INSERT INTO notification_settings (user_id) VALUES ($1)
       ON CONFLICT (user_id) DO UPDATE SET user_id = EXCLUDED.user_id RETURNING *`,
      [request.user.id],
    );
    return {
      pushEnabled: row?.push_enabled ?? true,
      milestones: row?.milestones ?? true,
      spikes: row?.spikes ?? true,
      revenue: row?.revenue ?? true,
      contentPerformance: row?.content_performance ?? true,
      unusualEngagement: row?.unusual_engagement ?? true,
      quietHoursEnabled: row?.quiet_hours_enabled ?? false,
      quietStart: row?.quiet_start ?? 22,
      quietEnd: row?.quiet_end ?? 8,
      followerMilestoneStep: row?.follower_milestone_step ?? 1000,
      viewsSpikePercent: row?.views_spike_percent ?? 50,
    };
  });

  app.put("/v1/notifications/settings", { preHandler: requireUser }, async (request) => {
    const body = notificationSettingsSchema.parse(request.body);
    const row = await queryOne<Record<string, any>>(
      `INSERT INTO notification_settings (
          user_id, push_enabled, milestones, spikes, revenue, content_performance,
          unusual_engagement, quiet_hours_enabled, quiet_start, quiet_end,
          follower_milestone_step, views_spike_percent, updated_at
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12, now())
       ON CONFLICT (user_id) DO UPDATE SET
          push_enabled = EXCLUDED.push_enabled,
          milestones = EXCLUDED.milestones,
          spikes = EXCLUDED.spikes,
          revenue = EXCLUDED.revenue,
          content_performance = EXCLUDED.content_performance,
          unusual_engagement = EXCLUDED.unusual_engagement,
          quiet_hours_enabled = EXCLUDED.quiet_hours_enabled,
          quiet_start = EXCLUDED.quiet_start,
          quiet_end = EXCLUDED.quiet_end,
          follower_milestone_step = EXCLUDED.follower_milestone_step,
          views_spike_percent = EXCLUDED.views_spike_percent,
          updated_at = now()
       RETURNING *`,
      [
        request.user.id,
        body.pushEnabled,
        body.milestones,
        body.spikes,
        body.revenue,
        body.contentPerformance,
        body.unusualEngagement,
        body.quietHoursEnabled,
        body.quietStart,
        body.quietEnd,
        body.followerMilestoneStep,
        body.viewsSpikePercent,
      ],
    );
    return {
      pushEnabled: row?.push_enabled ?? body.pushEnabled,
      milestones: row?.milestones ?? body.milestones,
      spikes: row?.spikes ?? body.spikes,
      revenue: row?.revenue ?? body.revenue,
      contentPerformance: row?.content_performance ?? body.contentPerformance,
      unusualEngagement: row?.unusual_engagement ?? body.unusualEngagement,
      quietHoursEnabled: row?.quiet_hours_enabled ?? body.quietHoursEnabled,
      quietStart: row?.quiet_start ?? body.quietStart,
      quietEnd: row?.quiet_end ?? body.quietEnd,
      followerMilestoneStep: row?.follower_milestone_step ?? body.followerMilestoneStep,
      viewsSpikePercent: row?.views_spike_percent ?? body.viewsSpikePercent,
    };
  });

  // ---------------------------------------------------------------- export
  app.get("/v1/export/csv", { preHandler: requireUser }, async (request, reply) => {
    const params = request.query as Record<string, string | undefined>;
    const range = parseRange(params.from, params.to);
    const rows = await query<Record<string, any>>(
      `SELECT day, platform, views, video_views, likes, comments, shares, profile_views,
              engagement, reach, impressions, saves, followers, subscribers, watch_minutes,
              revenue_cents, currency, revenue_source, mode
         FROM metrics_daily
        WHERE user_id = $1 AND day BETWEEN $2 AND $3
        ORDER BY day ASC, platform ASC`,
      [request.user.id, range.from, range.to],
    );
    const csv = toCsv(
      [
        "date",
        "platform",
        "views",
        "video_views",
        "likes",
        "comments",
        "shares",
        "profile_views",
        "engagement",
        "reach",
        "impressions",
        "saves",
        "followers",
        "subscribers",
        "watch_minutes",
        "revenue_cents",
        "currency",
        "revenue_source",
        "data_mode",
      ],
      rows.map((row) => [
        typeof row.day === "string" ? row.day : new Date(row.day).toISOString().slice(0, 10),
        row.platform,
        row.views,
        row.video_views,
        row.likes,
        row.comments,
        row.shares,
        row.profile_views,
        row.engagement,
        row.reach,
        row.impressions,
        row.saves,
        row.followers,
        row.subscribers,
        row.watch_minutes,
        row.revenue_cents,
        row.currency,
        row.revenue_source,
        row.mode,
      ]),
    );
    reply.header("content-type", "text/csv; charset=utf-8");
    reply.header(
      "content-disposition",
      `attachment; filename="pulseboard-${range.from}-to-${range.to}.csv"`,
    );
    return csv;
  });

  // ---------------------------------------------------------------- sync all
  app.post("/v1/sync", { preHandler: requireUser }, async (request) => {
    const results = await syncUser(request.user.id);
    return {
      ok: results.every((result) => result.status === "ok"),
      results,
      lastSyncedAt: await lastSyncedAt(request.user.id),
    };
  });

  app.get("/v1/sync/status", { preHandler: requireUser }, async (request) => ({
    lastSyncedAt: await lastSyncedAt(request.user.id),
  }));

}
