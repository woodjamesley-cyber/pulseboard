import assert from "node:assert/strict";
import pg from "pg";

/**
 * End-to-end smoke test against a running Pulseboard API and a real Postgres.
 *
 *   node scripts/smoke.ts            # BASE_URL default http://127.0.0.1:8787
 *
 * It registers a throwaway account, exercises auth, session rotation, password reset, per-user
 * isolation, OAuth configuration errors, then seeds *test fixtures* directly into the database to
 * prove the aggregation maths (sums, latest-follower stock, revenue, CSV) on known numbers.
 */

const BASE = (process.env.SMOKE_BASE_URL ?? "http://127.0.0.1:8787").replace(/\/$/, "");
const DATABASE_URL = process.env.DATABASE_URL ?? "postgres://pulseboard:pulseboard@localhost:55432/pulseboard";

let passed = 0;
function check(name: string, condition: boolean, detail?: unknown): void {
  if (!condition) {
    console.error(`✗ ${name}`, detail ?? "");
    process.exit(1);
  }
  passed += 1;
  console.log(`✓ ${name}`);
}

interface Response<T = any> {
  status: number;
  body: T;
}

async function call<T = any>(
  path: string,
  options: { method?: string; body?: unknown; token?: string } = {},
): Promise<Response<T>> {
  const response = await fetch(`${BASE}${path}`, {
    method: options.method ?? "GET",
    headers: {
      accept: "application/json",
      ...(options.body ? { "content-type": "application/json" } : {}),
      ...(options.token ? { authorization: `Bearer ${options.token}` } : {}),
    },
    body: options.body ? JSON.stringify(options.body) : undefined,
  });
  const text = await response.text();
  let body: any = text;
  try {
    body = JSON.parse(text);
  } catch {
    /* CSV and redirects stay as text */
  }
  return { status: response.status, body: body as T };
}

async function main(): Promise<void> {
  const health = await call("/health");
  check("health endpoint responds", health.status === 200 && health.body.ok === true, health);

  const stamp = Date.now();
  const email = `smoke+${stamp}@pulseboard.test`;
  const password = "Sup3rSecretPass";

  // ---------------------------------------------------------------- account
  const registered = await call("/v1/auth/register", {
    method: "POST",
    body: { email, password, displayName: "Smoke Tester" },
  });
  check("register returns tokens and the user", registered.status === 201 && Boolean(registered.body.accessToken), registered);
  const token: string = registered.body.accessToken;
  const refreshToken: string = registered.body.refreshToken;
  check("register lowercases and returns the email", registered.body.user.email === email);

  const duplicate = await call("/v1/auth/register", {
    method: "POST",
    body: { email, password, displayName: "Again" },
  });
  check("duplicate registration is rejected with 409", duplicate.status === 409, duplicate);

  const weak = await call("/v1/auth/register", {
    method: "POST",
    body: { email: `weak+${stamp}@pulseboard.test`, password: "short", displayName: "Weak" },
  });
  check("short passwords are rejected", weak.status === 400, weak);

  const me = await call("/v1/me", { token });
  check("me returns the authenticated profile", me.status === 200 && me.body.email === email, me);

  const unauthorised = await call("/v1/me");
  check("requests without a token get 401", unauthorised.status === 401, unauthorised);

  const badToken = await call("/v1/me", { token: "not-a-jwt" });
  check("invalid tokens get 401", badToken.status === 401, badToken);

  // ---------------------------------------------------------------- login/session
  const login = await call("/v1/auth/login", { method: "POST", body: { email, password } });
  check("login works", login.status === 200 && Boolean(login.body.accessToken), login);
  const loginRefresh: string = login.body.refreshToken;

  const wrongLogin = await call("/v1/auth/login", { method: "POST", body: { email, password: "wrong-password" } });
  check("wrong password is rejected", wrongLogin.status === 401, wrongLogin);

  const refreshed = await call("/v1/auth/refresh", { method: "POST", body: { refreshToken: loginRefresh } });
  check("refresh rotates the session", refreshed.status === 200 && refreshed.body.refreshToken !== loginRefresh, refreshed);

  const replay = await call("/v1/auth/refresh", { method: "POST", body: { refreshToken: loginRefresh } });
  check("a replayed refresh token is refused", replay.status === 401, replay);

  // ---------------------------------------------------------------- password reset
  const forgot = await call("/v1/auth/password/forgot", { method: "POST", body: { email } });
  check("forgot password issues a dev reset token", forgot.status === 200 && Boolean(forgot.body.resetToken), forgot);
  const reset = await call("/v1/auth/password/reset", {
    method: "POST",
    body: { token: forgot.body.resetToken, password: "NewSecretPass9" },
  });
  check("password reset succeeds", reset.status === 200 && reset.body.ok === true, reset);
  const loginNew = await call("/v1/auth/login", { method: "POST", body: { email, password: "NewSecretPass9" } });
  check("login works with the new password", loginNew.status === 200, loginNew);
  const oldSession = await call("/v1/me", { token });
  check("resetting a password revokes old sessions", oldSession.status === 401, oldSession);

  const freshToken: string = loginNew.body.accessToken;

  // ---------------------------------------------------------------- platforms
  const platforms = await call("/v1/platforms", { token: freshToken });
  check("nine platforms are listed", platforms.status === 200 && platforms.body.length === 9, platforms.body?.length);
  check(
    "unconfigured OAuth is reported honestly",
    platforms.body.every((platform: any) => platform.oauthConfigured === false),
  );
  const youtube = platforms.body.find((platform: any) => platform.id === "youtube");
  check("youtube declares its env requirements", youtube.requiredEnv.includes("GOOGLE_CLIENT_ID"), youtube);
  check("youtube exposes a revenue explanation", youtube.revenueNote.length > 30);

  const oauthStart = await call("/v1/oauth/youtube/start", { token: freshToken });
  check("connecting an unconfigured platform returns 503 with the missing env", oauthStart.status === 503 && oauthStart.body.requiredEnv.includes("GOOGLE_CLIENT_ID"), oauthStart);

  const connections = await call("/v1/connections", { token: freshToken });
  check("a new account has no connections", connections.status === 200 && connections.body.length === 0, connections);

  // ---------------------------------------------------------------- empty analytics
  const today = new Date().toISOString().slice(0, 10);
  const from = new Date(Date.now() - 29 * 86_400_000).toISOString().slice(0, 10);
  const emptyOverview = await call(`/v1/analytics/overview?from=${from}&to=${today}`, { token: freshToken });
  check(
    "empty account reports hasData=false and zero totals",
    emptyOverview.status === 200 && emptyOverview.body.hasData === false && emptyOverview.body.totals.views === 0,
    emptyOverview,
  );
  const emptyRevenue = await call(`/v1/revenue?from=${from}&to=${today}`, { token: freshToken });
  check("revenue is unavailable rather than invented", emptyRevenue.status === 200 && emptyRevenue.body.totalCents === 0, emptyRevenue);

  // ---------------------------------------------------------------- fixtures
  const client = new pg.Client({ connectionString: DATABASE_URL });
  await client.connect();
  const userId = me.body.id;
  const connection = await client.query<{ id: string }>(
    `INSERT INTO connections (user_id, platform, external_id, handle, display_name, status, capabilities, unavailable)
     VALUES ($1, 'youtube', 'smoke-channel', '@smoke', 'Smoke Channel', 'CONNECTED', '[]'::jsonb, '[]'::jsonb)
     RETURNING id`,
    [userId],
  );
  const connectionId = connection.rows[0]!.id;
  const day = (offset: number) => new Date(Date.now() - offset * 86_400_000).toISOString().slice(0, 10);
  const fixtures = [
    { offset: 2, views: 1000, likes: 100, comments: 10, shares: 5, followers: 5000, revenue: 250 },
    { offset: 1, views: 1500, likes: 150, comments: 20, shares: 10, followers: 5100, revenue: 400 },
    { offset: 0, views: 2000, likes: 180, comments: 25, shares: 15, followers: 5250, revenue: 350 },
  ];
  for (const fixture of fixtures) {
    await client.query(
      `INSERT INTO metrics_daily (connection_id, user_id, platform, day, mode, views, video_views, likes,
          comments, shares, engagement, followers, followers_delta, revenue_cents, currency, revenue_source)
       VALUES ($1,$2,'youtube',$3,'daily',$4,$4,$5,$6,$7,$8,$9,$10,$11,'USD','reported')`,
      [
        connectionId,
        userId,
        day(fixture.offset),
        fixture.views,
        fixture.likes,
        fixture.comments,
        fixture.shares,
        fixture.likes + fixture.comments + fixture.shares,
        fixture.followers,
        125,
        fixture.revenue,
      ],
    );
  }
  await client.query(
    `INSERT INTO content_items (connection_id, user_id, platform, external_id, title, published_at, views, likes, comments, shares, engagement_rate, kind)
     VALUES
       ($1,$2,'youtube','v1','Best video', now() - INTERVAL '1 day', 4000, 400, 40, 20, 11.5, 'video'),
       ($1,$2,'youtube','v2','Second video', now() - INTERVAL '2 days', 1800, 90, 10, 5, 5.8, 'video')`,
    [connectionId, userId],
  );
  await client.end();

  // ---------------------------------------------------------------- aggregation
  const overview = await call(`/v1/analytics/overview?from=${from}&to=${today}`, { token: freshToken });
  check("overview sums views across the window", overview.body.totals.views === 4500, overview.body.totals);
  check("overview sums likes", overview.body.totals.likes === 430, overview.body.totals);
  check("followers use the latest value, not a sum", overview.body.totals.followers === 5250, overview.body.totals);
  check("revenue is summed in cents", overview.body.totals.revenueCents === 1000, overview.body.totals);
  check("overview marks the data as synced", overview.body.hasData === true);
  check("platform summary is returned", overview.body.platforms.length === 1 && overview.body.platforms[0].platform === "youtube", overview.body.platforms);

  const narrower = await call(`/v1/analytics/overview?from=${day(1)}&to=${today}`, { token: freshToken });
  check("a narrower window only counts its own days", narrower.body.totals.views === 3500, narrower.body.totals.views);

  const series = await call(`/v1/analytics/timeseries?metric=views&from=${from}&to=${today}&granularity=day`, {
    token: freshToken,
  });
  check("timeseries returns one point per day with data", series.body.series[0].points.length === 3, series.body);
  check("timeseries values match the fixtures", series.body.series[0].points.reduce((sum: number, point: any) => sum + point.value, 0) === 4500);

  const split = await call(`/v1/analytics/timeseries?metric=views&from=${from}&to=${today}&granularity=day&split=platform`, {
    token: freshToken,
  });
  check("timeseries can split by platform", split.body.series.length === 1 && split.body.series[0].platform === "youtube");

  const platformPage = await call(`/v1/analytics/platforms/youtube?from=${from}&to=${today}`, { token: freshToken });
  check("platform analytics returns totals and series", platformPage.body.totals.views === 4500 && platformPage.body.series[0].points.length === 3, platformPage.body);

  const topViews = await call(`/v1/content/top?from=${from}&to=${today}&sort=views`, { token: freshToken });
  check("top content is sorted by views", topViews.body.items[0].title === "Best video", topViews.body.items.map((i: any) => i.title));

  const topEngagement = await call(`/v1/content/top?from=${from}&to=${today}&sort=engagement`, { token: freshToken });
  check("top content can sort by engagement", topEngagement.body.items[0].engagementRate >= topEngagement.body.items[1].engagementRate);

  const revenue = await call(`/v1/revenue?from=${from}&to=${today}`, { token: freshToken });
  check("revenue is reported by platform", revenue.body.byPlatform[0].platform === "youtube" && revenue.body.byPlatform[0].cents === 1000, revenue.body.byPlatform);
  check("revenue is labelled as reported", revenue.body.byPlatform[0].source === "reported", revenue.body.byPlatform[0]);
  check("revenue periods include the month total", revenue.body.periods.month === 1000, revenue.body.periods);

  const insights = await call(`/v1/insights?from=${from}&to=${today}`, { token: freshToken });
  check("creator score is computed inside 0-100", insights.body.performanceScore.score >= 0 && insights.body.performanceScore.score <= 100, insights.body.performanceScore);
  check("engagement rate is a real ratio", typeof insights.body.engagementRate === "number" && insights.body.engagementRate > 0);
  check("best posting times come from content", Array.isArray(insights.body.bestPostingTimes));

  const csv = await fetch(`${BASE}/v1/export/csv?from=${from}&to=${today}`, {
    headers: { authorization: `Bearer ${freshToken}` },
  });
  const csvText = await csv.text();
  check("CSV export returns a CSV with the expected header", csv.status === 200 && csvText.startsWith("date,platform,views"), csvText.slice(0, 80));
  check("CSV export contains the fixture rows", csvText.split("\n").length >= 4, csvText.split("\n").length);

  // ---------------------------------------------------------------- notifications
  const settings = await call("/v1/notifications/settings", { token: freshToken });
  check("notification settings have defaults", settings.status === 200 && settings.body.pushEnabled === true, settings.body);
  const updated = await call("/v1/notifications/settings", {
    method: "PUT",
    token: freshToken,
    body: { ...settings.body, followerMilestoneStep: 500, quietHoursEnabled: true, quietStart: 23, quietEnd: 7 },
  });
  check("notification settings can be updated", updated.body.followerMilestoneStep === 500 && updated.body.quietHoursEnabled === true, updated.body);
  const list = await call("/v1/notifications", { token: freshToken });
  check("notifications list responds", list.status === 200 && Array.isArray(list.body.items), list.body);
  const read = await call("/v1/notifications/read", { method: "POST", token: freshToken, body: { all: true } });
  check("notifications can be marked read", read.status === 200 && read.body.ok === true);

  // ---------------------------------------------------------------- isolation
  const other = await call("/v1/auth/register", {
    method: "POST",
    body: { email: `other+${stamp}@pulseboard.test`, password, displayName: "Other User" },
  });
  const otherToken: string = other.body.accessToken;
  const otherConnections = await call("/v1/connections", { token: otherToken });
  check("a second user cannot see the first user's connections", otherConnections.body.length === 0, otherConnections.body);
  const otherOverview = await call(`/v1/analytics/overview?from=${from}&to=${today}`, { token: otherToken });
  check("a second user sees no analytics from another account", otherOverview.body.totals.views === 0, otherOverview.body.totals);
  const foreign = await call(`/v1/connections/${connectionId}/sync`, { method: "POST", token: otherToken });
  check("syncing someone else's connection is refused", foreign.status >= 400, foreign);
  const foreignDelete = await call(`/v1/connections/${connectionId}`, { method: "DELETE", token: otherToken });
  check("deleting someone else's connection is refused", foreignDelete.status === 404, foreignDelete);

  // ---------------------------------------------------------------- cleanup
  const deleted = await call(`/v1/connections/${connectionId}`, { method: "DELETE", token: freshToken });
  check("the owner can delete the fixture connection", deleted.status === 200, deleted);

  const logout = await call("/v1/auth/logout", { method: "POST", token: freshToken });
  check("logout revokes the session", logout.status === 200);
  const afterLogout = await call("/v1/me", { token: freshToken });
  check("access tokens stop working after logout", afterLogout.status === 401, afterLogout);

  console.log(`\n${passed} checks passed.`);
}

main().catch((error) => {
  console.error("smoke test failed:", error);
  process.exit(1);
});
