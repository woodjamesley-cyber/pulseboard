import { query } from "./db.ts";
import { addDays, daysBetween, todayIso } from "./http.ts";
import { findAdapter } from "./providers/registry.ts";

/**
 * All analytics are derived from `metrics_daily`, which only ever holds numbers returned by a
 * platform API (or deltas between two such snapshots). Nothing in this file invents values.
 */

const ADDITIVE_COLUMNS: Record<string, string> = {
  views: "views",
  videoViews: "video_views",
  likes: "likes",
  comments: "comments",
  shares: "shares",
  profileViews: "profile_views",
  engagement: "engagement",
  reach: "reach",
  impressions: "impressions",
  saves: "saves",
  reactions: "reactions",
  watchMinutes: "watch_minutes",
  revenueCents: "revenue_cents",
};

const DELTA_COLUMNS: Record<string, string> = {
  followers: "followers_delta",
  subscribers: "subscribers_delta",
};

const SORT_COLUMNS: Record<string, string> = {
  views: "views",
  likes: "likes",
  comments: "comments",
  shares: "shares",
  engagement: "engagement_rate",
};

const TOTALS_SQL = `
  COALESCE(SUM(views), 0)::bigint          AS views,
  COALESCE(SUM(video_views), 0)::bigint    AS video_views,
  COALESCE(SUM(likes), 0)::bigint          AS likes,
  COALESCE(SUM(comments), 0)::bigint       AS comments,
  COALESCE(SUM(shares), 0)::bigint         AS shares,
  COALESCE(SUM(profile_views), 0)::bigint  AS profile_views,
  COALESCE(SUM(engagement), 0)::bigint     AS engagement,
  COALESCE(SUM(reach), 0)::bigint          AS reach,
  COALESCE(SUM(impressions), 0)::bigint    AS impressions,
  COALESCE(SUM(saves), 0)::bigint          AS saves,
  COALESCE(SUM(reactions), 0)::bigint      AS reactions,
  COALESCE(SUM(watch_minutes), 0)::bigint  AS watch_minutes,
  COALESCE(SUM(revenue_cents), 0)::bigint  AS revenue_cents
`;

export interface Totals {
  views: number;
  videoViews: number;
  likes: number;
  comments: number;
  shares: number;
  followers: number;
  subscribers: number;
  profileViews: number;
  engagement: number;
  reach: number;
  impressions: number;
  saves: number;
  watchMinutes: number;
  revenueCents: number;
  reactions: number;
}

function emptyTotals(): Totals {
  return {
    views: 0,
    videoViews: 0,
    likes: 0,
    comments: 0,
    shares: 0,
    followers: 0,
    subscribers: 0,
    profileViews: 0,
    engagement: 0,
    reach: 0,
    impressions: 0,
    saves: 0,
    watchMinutes: 0,
    revenueCents: 0,
    reactions: 0,
  };
}

function toNumber(value: unknown): number {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

function mapTotals(row: Record<string, unknown> | undefined): Totals {
  if (!row) return emptyTotals();
  const totals = emptyTotals();
  for (const key of Object.keys(totals) as (keyof Totals)[]) {
    const column = key === "videoViews" ? "video_views" : key === "profileViews" ? "profile_views" : key === "watchMinutes" ? "watch_minutes" : key === "revenueCents" ? "revenue_cents" : key.toLowerCase();
    const value = row[column] ?? row[key];
    (totals as any)[key] = toNumber(value);
  }
  return totals;
}

async function additiveTotals(
  userId: string,
  from: string,
  to: string,
  platforms: string[] | null,
  platform?: string,
): Promise<Totals> {
  const rows = await query(
    `SELECT ${TOTALS_SQL}
       FROM metrics_daily
      WHERE user_id = $1
        AND day BETWEEN $2 AND $3
        AND ($4::text[] IS NULL OR platform = ANY($4::text[]))
        AND ($5::text IS NULL OR platform = $5)`,
    [userId, from, to, platforms, platform ?? null],
  );
  return mapTotals(rows[0]);
}

/**
 * Followers and subscribers are audience *sizes*, not increments. The most recent non-zero value per
 * connection inside the window is used so a dip does not silently vanish and totals stay accurate.
 */
async function audienceTotals(
  userId: string,
  to: string,
  platforms: string[] | null,
  platform?: string,
): Promise<{ followers: number; subscribers: number }> {
  const rows = await query(
    `SELECT COALESCE(SUM(latest.followers), 0)::bigint AS followers,
            COALESCE(SUM(latest.subscribers), 0)::bigint AS subscribers
       FROM (
         SELECT DISTINCT ON (connection_id) connection_id, followers, subscribers
           FROM metrics_daily
          WHERE user_id = $1
            AND day <= $2
            AND (followers > 0 OR subscribers > 0)
            AND ($3::text[] IS NULL OR platform = ANY($3::text[]))
            AND ($4::text IS NULL OR platform = $4)
          ORDER BY connection_id, day DESC
       ) AS latest`,
    [userId, to, platforms, platform ?? null],
  );
  const row = rows[0] ?? {};
  return { followers: toNumber(row.followers), subscribers: toNumber(row.subscribers) };
}

async function totalsFor(
  userId: string,
  from: string,
  to: string,
  platforms: string[] | null,
): Promise<Totals> {
  const [additive, audience] = await Promise.all([
    additiveTotals(userId, from, to, platforms),
    audienceTotals(userId, to, platforms),
  ]);
  return { ...additive, ...audience };
}

export async function lastSyncedAt(
  userId: string,
  platforms: string[] | null = null,
): Promise<string | null> {
  const rows = await query(
    `SELECT MAX(last_synced_at) AS last
       FROM connections
      WHERE user_id = $1 AND status <> 'DISCONNECTED'
        AND ($2::text[] IS NULL OR platform = ANY($2::text[]))`,
    [userId, platforms],
  );
  const value = rows[0]?.last;
  return value ? new Date(value).toISOString() : null;
}

export interface OverviewResult {
  from: string;
  to: string;
  totals: Totals;
  previous: Totals;
  platforms: {
    platform: string;
    totals: Totals;
    previous: Totals;
    connectionCount: number;
    lastSyncedAt: string | null;
    status: string;
  }[];
  lastSyncedAt: string | null;
  hasData: boolean;
  currency: string;
  revenueAvailablePlatforms: string[];
  dataQuality: string;
}

export async function buildOverview(
  userId: string,
  from: string,
  to: string,
  previousFrom: string,
  previousTo: string,
  platforms: string[] | null,
): Promise<OverviewResult> {
  const [totals, previous] = await Promise.all([
    totalsFor(userId, from, to, platforms),
    totalsFor(userId, previousFrom, previousTo, platforms),
  ]);

  const perPlatform = await query(
    `SELECT c.platform,
            COUNT(DISTINCT c.id)::int AS connection_count,
            MAX(c.last_synced_at) AS last_synced_at,
            MAX(c.status) AS status
       FROM connections c
      WHERE c.user_id = $1 AND c.status <> 'DISCONNECTED'
        AND ($2::text[] IS NULL OR c.platform = ANY($2::text[]))
      GROUP BY c.platform
      ORDER BY c.platform`,
    [userId, platforms],
  );

  const summaries = await Promise.all(
    perPlatform.map(async (row) => {
      const [platformTotals, platformPrevious] = await Promise.all([
        totalsFor(userId, from, to, null).then(async (aggregate) => {
          const scoped = await additiveTotals(userId, from, to, null, row.platform);
          const audience = await audienceTotals(userId, to, null, row.platform);
          return { ...scoped, ...audience, _unused: aggregate } as Totals;
        }),
        additiveTotals(userId, previousFrom, previousTo, null, row.platform).then(async (scoped) => ({
          ...scoped,
          ...(await audienceTotals(userId, previousTo, null, row.platform)),
        })),
      ]);
      return {
        platform: String(row.platform),
        totals: platformTotals,
        previous: platformPrevious,
        connectionCount: toNumber(row.connection_count),
        lastSyncedAt: row.last_synced_at ? new Date(row.last_synced_at).toISOString() : null,
        status: String(row.status ?? "CONNECTED"),
      };
    }),
  );

  const revenuePlatforms = await query(
    `SELECT DISTINCT platform FROM metrics_daily
      WHERE user_id = $1 AND revenue_cents > 0 AND day BETWEEN $2 AND $3`,
    [userId, from, to],
  );

  const metricRows = await query(
    `SELECT COUNT(*)::int AS rows FROM metrics_daily WHERE user_id = $1 AND day BETWEEN $2 AND $3`,
    [userId, from, to],
  );
  const rowCount = toNumber(metricRows[0]?.rows);

  const synced = await lastSyncedAt(userId, platforms);

  return {
    from,
    to,
    totals: stripInternal(totals),
    previous: stripInternal(previous),
    platforms: summaries,
    lastSyncedAt: synced,
    hasData: rowCount > 0,
    currency: "USD",
    revenueAvailablePlatforms: revenuePlatforms.map((row) => String(row.platform)),
    dataQuality: rowCount === 0 ? "empty" : synced ? "synced" : "partial",
  };
}

function stripInternal(totals: Totals): Totals {
  const copy: Record<string, unknown> = { ...totals };
  delete copy._unused;
  return copy as unknown as Totals;
}

export interface SeriesPoint {
  date: string;
  value: number;
}

export interface Series {
  key: string;
  platform: string | null;
  label: string;
  points: SeriesPoint[];
}

export async function buildTimeseries(
  userId: string,
  metric: string,
  from: string,
  to: string,
  granularity: string,
  platforms: string[] | null,
  split: boolean,
): Promise<{ series: Series[]; unit: string }> {
  const column = ADDITIVE_COLUMNS[metric] ?? DELTA_COLUMNS[metric];
  if (!column) throw new Error(`Unsupported metric '${metric}'`);
  const bucket =
    granularity === "month"
      ? "to_char(date_trunc('month', day), 'YYYY-MM-DD')"
      : granularity === "week"
        ? "to_char(date_trunc('week', day), 'YYYY-MM-DD')"
        : "to_char(day, 'YYYY-MM-DD')";

  const rows = split
    ? await query(
        `SELECT ${bucket} AS bucket, platform, COALESCE(SUM(${column}), 0)::bigint AS value
           FROM metrics_daily
          WHERE user_id = $1 AND day BETWEEN $2 AND $3
            AND ($4::text[] IS NULL OR platform = ANY($4::text[]))
          GROUP BY bucket, platform
          ORDER BY bucket`,
        [userId, from, to, platforms],
      )
    : await query(
        `SELECT ${bucket} AS bucket, COALESCE(SUM(${column}), 0)::bigint AS value
           FROM metrics_daily
          WHERE user_id = $1 AND day BETWEEN $2 AND $3
            AND ($4::text[] IS NULL OR platform = ANY($4::text[]))
          GROUP BY bucket
          ORDER BY bucket`,
        [userId, from, to, platforms],
      );

  if (!split) {
    return {
      unit: metric === "revenueCents" || metric === "revenue" ? "currency" : "count",
      series: [
        {
          key: metric,
          platform: null,
          label: metric,
          points: rows.map((row) => ({ date: String(row.bucket), value: toNumber(row.value) })),
        },
      ],
    };
  }

  const grouped = new Map<string, SeriesPoint[]>();
  for (const row of rows) {
    const platform = String(row.platform);
    const list = grouped.get(platform) ?? [];
    list.push({ date: String(row.bucket), value: toNumber(row.value) });
    grouped.set(platform, list);
  }
  return {
    unit: metric === "revenueCents" || metric === "revenue" ? "currency" : "count",
    series: [...grouped.entries()].map(([platform, points]) => ({
      key: `${metric}:${platform}`,
      platform,
      label: findAdapter(platform)?.name ?? platform,
      points,
    })),
  };
}

export async function buildPlatformAnalytics(
  userId: string,
  platform: string,
  from: string,
  to: string,
  previousFrom: string,
  previousTo: string,
) {
  const [scoped, previous] = await Promise.all([
    additiveTotals(userId, from, to, null, platform).then(async (additive) => ({
      ...additive,
      ...(await audienceTotals(userId, to, null, platform)),
    })),
    additiveTotals(userId, previousFrom, previousTo, null, platform).then(async (additive) => ({
      ...additive,
      ...(await audienceTotals(userId, previousTo, null, platform)),
    })),
  ]);

  const connection = await query(
    `SELECT id, metadata, last_synced_at, last_error, unavailable, capabilities
       FROM connections
      WHERE user_id = $1 AND platform = $2 AND status <> 'DISCONNECTED'
      ORDER BY last_synced_at DESC NULLS LAST
      LIMIT 1`,
    [userId, platform],
  );

  const extras: Record<string, number> = {};
  const metadata = connection[0]?.metadata as Record<string, any> | undefined;
  const snapshot = metadata?.lastSnapshot as Record<string, number> | undefined;
  if (snapshot) {
    for (const [key, value] of Object.entries(snapshot)) {
      if (typeof value === "number" && Number.isFinite(value)) extras[`lifetime${capitalise(key)}`] = value;
    }
  }

  const daily = await buildTimeseries(userId, "views", from, to, "day", [platform], false);

  return {
    platform,
    totals: scoped,
    previous,
    series: daily.series,
    unavailable: (connection[0]?.unavailable as { metric: string; reason: string }[] | undefined) ?? [],
    extras,
    lastSyncedAt: connection[0]?.last_synced_at
      ? new Date(connection[0].last_synced_at).toISOString()
      : null,
    hasData: scoped.views > 0 || scoped.likes > 0 || scoped.followers > 0 || daily.series[0]?.points.length > 0,
    currency: "USD",
    notes: (connection[0]?.last_error as string | undefined) ?? "",
  };
}

function capitalise(value: string): string {
  return value.charAt(0).toUpperCase() + value.slice(1);
}

export async function buildTopContent(
  userId: string,
  from: string,
  to: string,
  sort: string,
  platform: string | null,
  limit: number,
) {
  const sortColumn = SORT_COLUMNS[sort] ?? "views";
  const rows = await query(
    `SELECT id, platform, title, thumbnail_url, permalink, published_at, views, likes, comments,
            shares, saves, engagement_rate, duration_seconds, revenue_cents, kind
       FROM content_items
      WHERE user_id = $1
        AND published_at >= $2::date
        AND published_at < ($3::date + INTERVAL '1 day')
        AND ($4::text IS NULL OR platform = $4)
      ORDER BY ${sortColumn} DESC, views DESC
      LIMIT $5`,
    [userId, from, to, platform, Math.min(Math.max(limit, 1), 100)],
  );
  return rows.map((row) => ({
    id: String(row.id),
    platform: String(row.platform),
    title: String(row.title ?? ""),
    thumbnailUrl: row.thumbnail_url ?? null,
    permalink: row.permalink ?? null,
    publishedAt: row.published_at ? new Date(row.published_at).toISOString() : "",
    views: toNumber(row.views),
    likes: toNumber(row.likes),
    comments: toNumber(row.comments),
    shares: toNumber(row.shares),
    saves: toNumber(row.saves),
    engagementRate: toNumber(row.engagement_rate),
    durationSeconds: row.duration_seconds === null ? null : toNumber(row.duration_seconds),
    revenueCents: row.revenue_cents === null ? null : toNumber(row.revenue_cents),
    kind: String(row.kind ?? "post"),
  }));
}

export async function buildRevenue(userId: string, from: string, to: string) {
  const byPlatform = await query(
    `SELECT platform,
            COALESCE(SUM(revenue_cents), 0)::bigint AS cents,
            MAX(revenue_source) AS source,
            MAX(currency) AS currency
       FROM metrics_daily
      WHERE user_id = $1 AND day BETWEEN $2 AND $3
      GROUP BY platform
      ORDER BY cents DESC`,
    [userId, from, to],
  );

  const connected = await query(
    `SELECT DISTINCT platform FROM connections WHERE user_id = $1 AND status <> 'DISCONNECTED'`,
    [userId],
  );

  const rows = [...connected]
    .map((row) => String(row.platform))
    .sort()
    .map((platform) => {
      const match = byPlatform.find((entry) => String(entry.platform) === platform);
      const adapter = findAdapter(platform);
      const cents = match ? toNumber(match.cents) : 0;
      const source = match && cents > 0 ? String(match.source) : adapter?.revenueAccess ?? "unavailable";
      return {
        platform,
        cents,
        source: cents > 0 ? source : adapter?.revenueAccess === "reported" ? "unavailable" : adapter?.revenueAccess ?? "unavailable",
        note:
          cents > 0
            ? "Earnings reported by the platform's own analytics API."
            : adapter?.revenueNote ?? "This platform does not provide revenue data.",
        currency: match?.currency ? String(match.currency) : "USD",
      };
    });

  const series = await query(
    `SELECT to_char(day, 'YYYY-MM-DD') AS day, COALESCE(SUM(revenue_cents), 0)::bigint AS cents
       FROM metrics_daily
      WHERE user_id = $1 AND day BETWEEN $2 AND $3
      GROUP BY day ORDER BY day`,
    [userId, from, to],
  );

  const today = todayIso();
  const periodTotals = await query(
    `SELECT
        COALESCE(SUM(CASE WHEN day = $2::date THEN revenue_cents ELSE 0 END), 0)::bigint AS today,
        COALESCE(SUM(CASE WHEN day >= $2::date - INTERVAL '6 days' THEN revenue_cents ELSE 0 END), 0)::bigint AS week,
        COALESCE(SUM(CASE WHEN day >= $2::date - INTERVAL '29 days' THEN revenue_cents ELSE 0 END), 0)::bigint AS month,
        COALESCE(SUM(CASE WHEN day >= $2::date - INTERVAL '364 days' THEN revenue_cents ELSE 0 END), 0)::bigint AS year,
        COALESCE(SUM(revenue_cents), 0)::bigint AS all_time
       FROM metrics_daily WHERE user_id = $1`,
    [userId, today],
  );

  const totalCents = rows.reduce((sum, row) => sum + (row.source === "unavailable" ? 0 : row.cents), 0);

  return {
    currency: "USD",
    totalCents,
    byPlatform: rows,
    series: [
      {
        key: "revenue",
        platform: null,
        label: "Revenue",
        points: series.map((row) => ({ date: String(row.day), value: toNumber(row.cents) })),
      },
    ],
    periods: {
      today: toNumber(periodTotals[0]?.today),
      week: toNumber(periodTotals[0]?.week),
      month: toNumber(periodTotals[0]?.month),
      year: toNumber(periodTotals[0]?.year),
      all: toNumber(periodTotals[0]?.all_time),
    },
    hasData: totalCents > 0,
    disclosure:
      "Revenue figures are reported by each platform's own analytics API. Platforms that do not expose earnings show 'Not available' — Pulseboard never estimates revenue.",
    lastSyncedAt: await lastSyncedAt(userId),
  };
}

export async function buildInsights(userId: string, from: string, to: string) {
  const totals = await totalsFor(userId, from, to, null);
  const days = daysBetween(from, to);

  const daily = await query(
    `SELECT to_char(day, 'YYYY-MM-DD') AS day,
            COALESCE(SUM(views), 0)::bigint AS views,
            COALESCE(SUM(engagement), 0)::bigint AS engagement,
            COALESCE(SUM(followers_delta), 0)::bigint AS followers_delta
       FROM metrics_daily
      WHERE user_id = $1 AND day BETWEEN $2 AND $3
      GROUP BY day ORDER BY day`,
    [userId, from, to],
  );

  const points = daily.map((row) => ({
    day: String(row.day),
    views: toNumber(row.views),
    engagement: toNumber(row.engagement),
    followers: toNumber(row.followers_delta),
  }));

  const engagementRate =
    totals.views > 0 ? round(((totals.likes + totals.comments + totals.shares) / totals.views) * 100, 2) : null;

  // Linear least squares over the daily view series gives an honest, explainable projection.
  let prediction: Record<string, unknown> | null = null;
  if (points.length >= 7) {
    const n = points.length;
    const sumX = (n * (n - 1)) / 2;
    const sumY = points.reduce((sum, point) => sum + point.views, 0);
    const sumXY = points.reduce((sum, point, index) => sum + index * point.views, 0);
    const sumXX = points.reduce((sum, _point, index) => sum + index * index, 0);
    const denominator = n * sumXX - sumX * sumX;
    const slope = denominator === 0 ? 0 : (n * sumXY - sumX * sumY) / denominator;
    const intercept = (sumY - slope * sumX) / n;
    const mean = sumY / n;
    const ssTot = points.reduce((sum, point) => sum + (point.views - mean) ** 2, 0);
    const ssRes = points.reduce((sum, point, index) => sum + (point.views - (intercept + slope * index)) ** 2, 0);
    const rSquared = ssTot === 0 ? 0 : Math.max(0, Math.min(1, 1 - ssRes / ssTot));
    const forecast: { date: string; value: number }[] = [];
    let next30 = 0;
    for (let index = 1; index <= 30; index += 1) {
      const value = Math.max(0, intercept + slope * (n - 1 + index));
      next30 += value;
      forecast.push({ date: addDays(to, index), value: round(value, 0) });
    }
    prediction = {
      metric: "views",
      next30Days: Math.round(next30),
      confidence: rSquared > 0.6 && n >= 21 ? "medium" : "low",
      points: forecast.filter((_, index) => index % 3 === 0),
      method: `Least-squares trend over ${n} daily points (R² ${round(rSquared, 2)}). A projection from observed data, not a platform guarantee.`,
    };
  }

  const postingRows = await query(
    `SELECT EXTRACT(DOW FROM published_at)::int AS dow,
            EXTRACT(HOUR FROM published_at)::int AS hour,
            COUNT(*)::int AS posts,
            COALESCE(AVG(engagement_rate), 0) AS avg_rate,
            COALESCE(AVG(views), 0) AS avg_views
       FROM content_items
      WHERE user_id = $1 AND published_at >= $2::date AND published_at < ($3::date + INTERVAL '1 day')
      GROUP BY dow, hour
      HAVING COUNT(*) >= 1
      ORDER BY avg_rate DESC, avg_views DESC
      LIMIT 6`,
    [userId, from, to],
  );

  const dayNames = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
  const bestPostingTimes = postingRows.map((row) => {
    const avgRate = toNumber(row.avg_rate);
    const avgViews = toNumber(row.avg_views);
    return {
      dayOfWeek: dayNames[toNumber(row.dow)] ?? "Mon",
      hour: toNumber(row.hour),
      score: round(avgRate * 2 + Math.log10(Math.max(avgViews, 1)), 2),
    };
  });

  const weekly = await query(
    `SELECT to_char(date_trunc('week', day), 'YYYY-MM-DD') AS week,
            COALESCE(SUM(followers_delta), 0)::bigint AS delta
       FROM metrics_daily
      WHERE user_id = $1 AND day BETWEEN $2 AND $3
      GROUP BY week ORDER BY week`,
    [userId, from, to],
  );

  const components = {
    reach: Math.min(100, Math.round(Math.log10(Math.max(totals.views, 1)) * 14)),
    engagement: Math.min(100, Math.round((engagementRate ?? 0) * 8)),
    consistency: Math.min(100, Math.round((points.filter((point) => point.views > 0).length / Math.max(days, 1)) * 100)),
    growth: Math.min(100, Math.max(0, Math.round(50 + (totals.followers > 0 ? (points.reduce((sum, p) => sum + p.followers, 0) / totals.followers) * 500 : 0)))),
  };
  const score = Math.round(
    components.reach * 0.3 + components.engagement * 0.3 + components.consistency * 0.2 + components.growth * 0.2,
  );
  const grade = score >= 85 ? "A" : score >= 70 ? "B" : score >= 55 ? "C" : score >= 40 ? "D" : "E";

  return {
    performanceScore: { score, grade, components },
    prediction,
    bestPostingTimes,
    engagementRate,
    followerGrowthWeeks: weekly.map((row) => ({ date: String(row.week), value: toNumber(row.delta) })),
    notes:
      "Creator score combines reach (30%), engagement rate (30%), posting consistency (20%) and follower growth (20%). Predictions use a least-squares trend over your own daily data.",
    hasData: points.length > 0,
  };
}

function round(value: number, digits: number): number {
  const factor = 10 ** digits;
  return Math.round(value * factor) / factor;
}
