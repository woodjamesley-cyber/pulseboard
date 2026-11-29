import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth";
const TOKEN_URL = "https://oauth2.googleapis.com/token";
const DATA_API = "https://www.googleapis.com/youtube/v3";
const ANALYTICS_API = "https://youtubeanalytics.googleapis.com/v2/reports";

const SCOPES = [
  "https://www.googleapis.com/auth/youtube.readonly",
  "https://www.googleapis.com/auth/yt-analytics.readonly",
];

interface GoogleTokenResponse {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
  scope?: string;
  error?: string;
  error_description?: string;
}

interface AnalyticsReport {
  columnHeaders?: { name: string }[];
  rows?: (string | number)[][];
}

interface YouTubeChannel {
  id: string;
  snippet?: { title?: string; customUrl?: string; thumbnails?: Record<string, { url?: string }> };
  statistics?: { viewCount?: string; subscriberCount?: string; videoCount?: string; hiddenSubscriberCount?: boolean };
  contentDetails?: { relatedPlaylists?: { uploads?: string } };
}

function scopesFrom(raw: string | undefined): string[] {
  return (raw ?? "").split(" ").filter(Boolean);
}

/**
 * Google returns the granted scopes on the token response. If the user declined the analytics scope
 * we still connect (channel identity works) but every aggregate call would fail, so the sync layer is
 * told exactly which scopes exist through the stored scope list.
 */
export const youtubeAdapter: PlatformAdapter = {
  id: "youtube",
  name: "YouTube",
  glyph: "YT",
  color: "#FF0033",
  accessTier: "self-serve",
  revenueAccess: "reported",
  revenueNote:
    "Revenue is the channel's estimated revenue from the YouTube Analytics API (monetary scope). It is only returned for channels linked to the YouTube Partner Programme; otherwise the API refuses the call and Pulseboard shows 'Not available'.",
  notes:
    "Uses YouTube Data API v3 for channel identity and uploads, and YouTube Analytics API v2 for daily views, watch time and revenue.",
  setupDocsUrl: "https://developers.google.com/youtube/analytics",
  requiredEnv: ["GOOGLE_CLIENT_ID", "GOOGLE_CLIENT_SECRET"],
  get configured() {
    return hasCreds("GOOGLE_CLIENT_ID", "GOOGLE_CLIENT_SECRET");
  },
  capabilities: [
    "views",
    "likes",
    "comments",
    "subscribers",
    "watchMinutes",
    "avgViewDuration",
    "content",
    "revenue",
  ],
  unavailable: [
    {
      metric: "shares",
      reason: "The YouTube Data and Analytics APIs do not expose share counts for a channel.",
    },
    {
      metric: "saves",
      reason: "YouTube has no saved-post concept in its public APIs.",
    },
    {
      metric: "profileViews",
      reason: "Channel page visits are not part of the public YouTube Analytics metric list.",
    },
    {
      metric: "reach",
      reason: "Reach is not reported by YouTube; impressions and CTR are, and require the analytics scope.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_id: optionalEnv("GOOGLE_CLIENT_ID"),
      redirect_uri: redirectUri,
      response_type: "code",
      scope: [...SCOPES, "https://www.googleapis.com/auth/yt-analytics-monetary.readonly"].join(" "),
      access_type: "offline",
      include_granted_scopes: "true",
      prompt: "consent",
      state,
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const payload = await requestJson<GoogleTokenResponse>(TOKEN_URL, {
      method: "POST",
      platform: "Google OAuth",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        code,
        client_id: optionalEnv("GOOGLE_CLIENT_ID"),
        client_secret: optionalEnv("GOOGLE_CLIENT_SECRET"),
        redirect_uri: redirectUri,
        grant_type: "authorization_code",
      }),
    });
    if (!payload.access_token) {
      throw platformUnavailable(
        `Google did not return an access token: ${payload.error_description ?? payload.error ?? "unknown error"}`,
      );
    }
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: scopesFrom(payload.scope),
    };
  },

  async refresh(token: TokenSet): Promise<TokenSet> {
    if (!token.refreshToken) throw platformUnavailable("YouTube authorisation expired. Reconnect the channel.");
    const payload = await requestJson<GoogleTokenResponse>(TOKEN_URL, {
      method: "POST",
      platform: "Google OAuth",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        refresh_token: token.refreshToken,
        client_id: optionalEnv("GOOGLE_CLIENT_ID"),
        client_secret: optionalEnv("GOOGLE_CLIENT_SECRET"),
        grant_type: "refresh_token",
      }),
    });
    if (!payload.access_token) {
      throw platformUnavailable("YouTube authorisation expired. Reconnect the channel.");
    }
    return {
      accessToken: payload.access_token,
      refreshToken: token.refreshToken,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const payload = await requestJson<{ items?: YouTubeChannel[] }>(
      withQuery(`${DATA_API}/channels`, { part: "snippet,statistics,contentDetails", mine: "true" }),
      { platform: "YouTube Data API", headers: { authorization: `Bearer ${token.accessToken}` } },
    );
    const channel = payload.items?.[0];
    if (!channel) {
      throw platformUnavailable("This Google account has no YouTube channel.");
    }
    return {
      externalId: channel.id,
      handle: channel.snippet?.customUrl ?? channel.snippet?.title ?? channel.id,
      displayName: channel.snippet?.title ?? "YouTube channel",
      avatarUrl: channel.snippet?.thumbnails?.default?.url ?? null,
      followerCount: Number(channel.statistics?.subscriberCount ?? 0) || null,
      metadata: {
        uploadsPlaylist: channel.contentDetails?.relatedPlaylists?.uploads ?? null,
        videoCount: Number(channel.statistics?.videoCount ?? 0),
        hiddenSubscriberCount: Boolean(channel.statistics?.hiddenSubscriberCount),
      },
    };
  },

  async collect({ accessToken, from, to }): Promise<Collected> {
    const auth = { authorization: `Bearer ${accessToken}` };
    const daily: NonNullable<Collected["daily"]> = [];
    const notes: string[] = [];

    const metrics = [
      "views",
      "likes",
      "comments",
      "shares",
      "estimatedMinutesWatched",
      "averageViewDuration",
      "subscribersGained",
      "subscribersLost",
    ];

    const report = await requestJson<AnalyticsReport>(
      withQuery(ANALYTICS_API, {
        ids: "channel==MINE",
        startDate: from,
        endDate: to,
        metrics: metrics.join(","),
        dimensions: "day",
        sort: "day",
      }),
      { platform: "YouTube Analytics API", headers: auth },
    );

    const names = (report.columnHeaders ?? []).map((header) => header.name);
    const column = (name: string) => names.indexOf(name);
    for (const row of report.rows ?? []) {
      const value = (name: string): number => {
        const index = column(name);
        return index >= 0 ? Number(row[index] ?? 0) : 0;
      };
      const gained = value("subscribersGained");
      const lost = value("subscribersLost");
      const likes = value("likes");
      const comments = value("comments");
      const shares = value("shares");
      daily.push({
        day: String(row[column("day")] ?? row[0]),
        views: value("views"),
        videoViews: value("views"),
        likes,
        comments,
        shares,
        watchMinutes: value("estimatedMinutesWatched"),
        avgViewDurationS: value("averageViewDuration"),
        subscribersDelta: gained - lost,
        engagement: likes + comments + shares,
      });
    }

    // Revenue is a separate report and needs the monetary scope. A refusal is expected for channels
    // outside the Partner Programme and is reported as "not available", never estimated locally.
    let revenueReport: AnalyticsReport | null = null;
    try {
      revenueReport = await requestJson<AnalyticsReport>(
        withQuery(ANALYTICS_API, {
          ids: "channel==MINE",
          startDate: from,
          endDate: to,
          metrics: "estimatedRevenue",
          dimensions: "day",
          sort: "day",
          currency: "USD",
        }),
        { platform: "YouTube Analytics API (revenue)", headers: auth },
      );
    } catch (error) {
      notes.push(
        error instanceof Error
          ? `Revenue unavailable: ${error.message}`
          : "Revenue unavailable for this channel.",
      );
    }
    if (revenueReport) {
      const revenueByDay = new Map<string, number>();
      for (const row of revenueReport.rows ?? []) {
        const day = String(row[0]);
        revenueByDay.set(day, Math.round(Number(row[1] ?? 0) * 100));
      }
      for (const row of daily) {
        const cents = revenueByDay.get(row.day);
        if (cents !== undefined) {
          row.revenueCents = cents;
          row.currency = "USD";
          row.revenueSource = "reported";
        }
      }
    }

    const content = await collectContent(accessToken, auth, from, to);

    const channelPayload = await requestJson<{ items?: YouTubeChannel[] }>(
      withQuery(`${DATA_API}/channels`, { part: "statistics", mine: "true" }),
      { platform: "YouTube Data API", headers: auth },
    );
    const stats = channelPayload.items?.[0]?.statistics;

    return {
      daily,
      snapshot: stats
        ? {
            day: to,
            subscribers: Number(stats.subscriberCount ?? 0) || undefined,
            followers: Number(stats.subscriberCount ?? 0) || undefined,
          }
        : undefined,
      content,
      notes: notes.length ? notes.join(" ") : undefined,
    };
  },
};

async function collectContent(
  accessToken: string,
  auth: Record<string, string>,
  from: string,
  to: string,
): Promise<CollectedContent[]> {
  const channelPayload = await requestJson<{ items?: YouTubeChannel[] }>(
    withQuery(`${DATA_API}/channels`, { part: "contentDetails", mine: "true" }),
    { platform: "YouTube Data API", headers: auth },
  );
  const uploads = channelPayload.items?.[0]?.contentDetails?.relatedPlaylists?.uploads;
  if (!uploads) return [];

  const playlist = await requestJson<{
    items?: {
      snippet?: { title?: string; publishedAt?: string; thumbnails?: Record<string, { url?: string }> };
      contentDetails?: { videoId?: string };
    }[];
  }>(
    withQuery(`${DATA_API}/playlistItems`, {
      part: "snippet,contentDetails",
      playlistId: uploads,
      maxResults: 40,
    }),
    { platform: "YouTube Data API", headers: auth },
  );

  const ids = (playlist.items ?? [])
    .map((item) => item.contentDetails?.videoId)
    .filter((id): id is string => Boolean(id));
  if (ids.length === 0) return [];

  const videos = await requestJson<{
    items?: {
      id: string;
      snippet?: { title?: string; publishedAt?: string; thumbnails?: Record<string, { url?: string }> };
      statistics?: { viewCount?: string; likeCount?: string; commentCount?: string };
      contentDetails?: { duration?: string };
    }[];
  }>(withQuery(`${DATA_API}/videos`, { part: "snippet,statistics,contentDetails", id: ids.join(",") }), {
    platform: "YouTube Data API",
    headers: auth,
  });

  const fromMs = Date.parse(`${from}T00:00:00Z`);
  const toMs = Date.parse(`${to}T23:59:59Z`);

  return (videos.items ?? [])
    .map((video): CollectedContent => {
      const published = video.snippet?.publishedAt ?? new Date().toISOString();
      const views = Number(video.statistics?.viewCount ?? 0);
      const likes = Number(video.statistics?.likeCount ?? 0);
      const comments = Number(video.statistics?.commentCount ?? 0);
      return {
        externalId: video.id,
        title: video.snippet?.title ?? "Untitled video",
        thumbnailUrl: video.snippet?.thumbnails?.medium?.url ?? video.snippet?.thumbnails?.default?.url ?? null,
        permalink: `https://www.youtube.com/watch?v=${video.id}`,
        kind: "video",
        publishedAt: published,
        views,
        likes,
        comments,
        durationSeconds: parseIsoDuration(video.contentDetails?.duration),
      };
    })
    .filter((item) => {
      const published = Date.parse(item.publishedAt);
      return Number.isFinite(published) ? published >= fromMs && published <= toMs : true;
    });
}

function parseIsoDuration(value: string | undefined): number | null {
  if (!value) return null;
  const match = /^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$/.exec(value);
  if (!match) return null;
  const [, days, hours, minutes, seconds] = match;
  return (
    Number(days ?? 0) * 86_400 +
    Number(hours ?? 0) * 3600 +
    Number(minutes ?? 0) * 60 +
    Number(seconds ?? 0)
  );
}
