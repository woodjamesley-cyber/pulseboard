import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, MetricRow, PlatformAdapter, TokenSet } from "./types.ts";

const GRAPH = "https://graph.facebook.com/v20.0";
const AUTHORIZE_URL = "https://www.facebook.com/v20.0/dialog/oauth";

/**
 * Instagram professional accounts are reached through the Facebook Graph API: the user signs in with
 * Facebook, Pulseboard lists their Pages and picks the Instagram business account attached to each.
 * A personal Instagram account has no API access — that is explained in the UI rather than faked.
 */
const SCOPES = [
  "instagram_basic",
  "instagram_manage_insights",
  "pages_show_list",
  "pages_read_engagement",
  "business_management",
];

interface GraphError {
  error?: { message?: string; type?: string; code?: number };
}

interface IgAccount {
  id: string;
  username?: string;
  name?: string;
  followers_count?: number;
  media_count?: number;
  profile_picture_url?: string;
}

interface IgPage {
  id: string;
  name?: string;
  access_token?: string;
  instagram_business_account?: IgAccount;
}

interface IgMedia {
  id: string;
  caption?: string;
  media_type?: string;
  media_product_type?: string;
  media_url?: string;
  thumbnail_url?: string;
  permalink?: string;
  timestamp?: string;
  like_count?: number;
  comments_count?: number;
}

interface InsightValue {
  name?: string;
  values?: { value?: number; end_time?: string }[];
  total_value?: { value?: number };
}

interface InsightResponse {
  data?: InsightValue[];
}

function graphError(payload: unknown, fallback: string): never {
  const message = (payload as GraphError)?.error?.message ?? fallback;
  throw platformUnavailable(`Instagram: ${message}`);
}

export const instagramAdapter: PlatformAdapter = {
  id: "instagram",
  name: "Instagram",
  glyph: "IG",
  color: "#E1306C",
  accessTier: "self-serve (Meta app review for insights)",
  revenueAccess: "unavailable",
  revenueNote:
    "Instagram's Graph API exposes no creator earnings. Revenue is shown as unavailable for Instagram rather than estimated.",
  notes:
    "Requires an Instagram professional (business or creator) account linked to a Facebook Page, and a Meta app with the Instagram Graph API products approved. Personal accounts cannot be connected by any API.",
  setupDocsUrl: "https://developers.facebook.com/docs/instagram-platform/insights",
  requiredEnv: ["META_APP_ID", "META_APP_SECRET"],
  get configured() {
    return hasCreds("META_APP_ID", "META_APP_SECRET");
  },
  capabilities: ["followers", "reach", "profileViews", "likes", "comments", "saves", "shares", "content"],
  unavailable: [
    {
      metric: "revenue",
      reason: "No Instagram API returns creator payouts or bonuses.",
    },
    {
      metric: "subscribers",
      reason: "Instagram counts followers, not subscribers.",
    },
    {
      metric: "watchMinutes",
      reason: "Instagram does not expose watch time through the Graph API.",
    },
    {
      metric: "shares",
      reason:
        "Share counts exist on Reels only and depend on the Graph API version; where Meta omits them Pulseboard reports 'Not available'.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_id: optionalEnv("META_APP_ID"),
      redirect_uri: redirectUri,
      state,
      response_type: "code",
      scope: SCOPES.join(","),
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const shortLived = await requestJson<{ access_token?: string; expires_in?: number }>(
      withQuery(`${GRAPH}/oauth/access_token`, {
        client_id: optionalEnv("META_APP_ID"),
        client_secret: optionalEnv("META_APP_SECRET"),
        redirect_uri: redirectUri,
        code,
      }),
      { platform: "Meta" },
    );
    if (!shortLived.access_token) graphError(shortLived, "Meta did not return an access token.");
    const longLived = await requestJson<{ access_token?: string; expires_in?: number }>(
      withQuery(`${GRAPH}/oauth/access_token`, {
        grant_type: "fb_exchange_token",
        client_id: optionalEnv("META_APP_ID"),
        client_secret: optionalEnv("META_APP_SECRET"),
        fb_exchange_token: shortLived.access_token,
      }),
      { platform: "Meta" },
    );
    return {
      accessToken: longLived.access_token ?? shortLived.access_token!,
      refreshToken: null,
      expiresAt: longLived.expires_in ? new Date(Date.now() + longLived.expires_in * 1000) : null,
      scopes: SCOPES,
    };
  },

  async refresh(): Promise<TokenSet> {
    throw platformUnavailable(
      "Instagram tokens cannot be refreshed automatically. Reconnect the account to renew access.",
    );
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const page = await firstInstagramPage(token.accessToken);
    const account = page.instagram_business_account!;
    return {
      externalId: account.id,
      handle: account.username ? `@${account.username}` : account.id,
      displayName: account.name ?? account.username ?? "Instagram account",
      avatarUrl: account.profile_picture_url ?? null,
      followerCount: account.followers_count ?? null,
      metadata: {
        pageId: page.id,
        pageName: page.name ?? null,
        pageAccessToken: page.access_token ?? null,
        mediaCount: account.media_count ?? 0,
        username: account.username ?? null,
      },
    };
  },

  async collect({ accessToken, externalId, from, to }): Promise<Collected> {
    const notes: string[] = [];
    const daily: MetricRow[] = [];

    // Per-day audience metrics. Each metric is requested on its own because Meta retires individual
    // metrics between Graph versions; a retired metric must not fail the whole sync.
    const dailyMetrics: { name: string; key: keyof MetricRow }[] = [
      { name: "reach", key: "reach" },
      { name: "profile_views", key: "profileViews" },
      { name: "impressions", key: "impressions" },
    ];

    const byDay = new Map<string, MetricRow>();
    for (const metric of dailyMetrics) {
      try {
        const payload = await requestJson<InsightResponse>(
          withQuery(`${GRAPH}/${externalId}/insights`, {
            metric: metric.name,
            period: "day",
            since: from,
            until: to,
            access_token: accessToken,
          }),
          { platform: "Instagram" },
        );
        for (const series of payload.data ?? []) {
          for (const point of series.values ?? []) {
            const day = (point.end_time ?? "").slice(0, 10);
            if (!day) continue;
            const row = byDay.get(day) ?? { day };
            (row as any)[metric.key] = Number(point.value ?? 0);
            byDay.set(day, row);
          }
        }
      } catch (error) {
        notes.push(
          `${metric.name} unavailable: ${error instanceof Error ? error.message : "request refused"}`,
        );
      }
    }
    daily.push(...byDay.values());

    // Audience size and recent media.
    let followers: number | undefined;
    try {
      const account = await requestJson<{ followers_count?: number }>(
        withQuery(`${GRAPH}/${externalId}`, { fields: "followers_count", access_token: accessToken }),
        { platform: "Instagram" },
      );
      followers = account.followers_count;
    } catch {
      notes.push("Follower count unavailable for this account.");
    }

    const mediaPayload = await requestJson<{ data?: IgMedia[] }>(
      withQuery(`${GRAPH}/${externalId}/media`, {
        fields:
          "id,caption,media_type,media_product_type,media_url,thumbnail_url,permalink,timestamp,like_count,comments_count",
        limit: 40,
        access_token: accessToken,
      }),
      { platform: "Instagram" },
    );

    const content: CollectedContent[] = [];
    let totals = { views: 0, likes: 0, comments: 0, shares: 0, saves: 0 };
    for (const media of (mediaPayload.data ?? []).slice(0, 25)) {
      const insights = await mediaInsights(media.id, accessToken, notes);
      const views = insights.views ?? 0;
      const shares = insights.shares ?? 0;
      const saves = insights.saves ?? 0;
      const reach = insights.reach ?? 0;
      const likes = media.like_count ?? 0;
      const comments = media.comments_count ?? 0;
      totals = {
        views: totals.views + views,
        likes: totals.likes + likes,
        comments: totals.comments + comments,
        shares: totals.shares + shares,
        saves: totals.saves + saves,
      };
      content.push({
        externalId: media.id,
        title: media.caption?.split("\n")[0]?.slice(0, 140) || `${media.media_product_type ?? media.media_type ?? "Post"}`,
        thumbnailUrl: media.thumbnail_url ?? media.media_url ?? null,
        permalink: media.permalink ?? null,
        kind: (media.media_product_type ?? media.media_type ?? "post").toLowerCase(),
        publishedAt: media.timestamp ?? new Date().toISOString(),
        views,
        likes,
        comments,
        shares,
        saves,
      });
      // Keep reach on the item level out of the totals to avoid double counting with daily reach.
      void reach;
    }

    return {
      daily,
      snapshot: { day: to, followers },
      content,
      notes: notes.length ? [...new Set(notes)].join(" ") : undefined,
    };
  },
};

async function firstInstagramPage(accessToken: string): Promise<IgPage> {
  const payload = await requestJson<{ data?: IgPage[] }>(
    withQuery(`${GRAPH}/me/accounts`, {
      fields: "id,name,access_token,instagram_business_account{id,username,name,followers_count,media_count,profile_picture_url}",
      limit: 25,
      access_token: accessToken,
    }),
    { platform: "Instagram" },
  );
  const page = (payload.data ?? []).find((item) => item.instagram_business_account?.id);
  if (!page) {
    throw platformUnavailable(
      "No Instagram professional account is linked to a Facebook Page you manage. Convert the Instagram account to a business or creator account and link it to a Page, then reconnect.",
    );
  }
  return page;
}

async function mediaInsights(
  mediaId: string,
  accessToken: string,
  notes: string[],
): Promise<{ views?: number; reach?: number; shares?: number; saves?: number }> {
  const out: { views?: number; reach?: number; shares?: number; saves?: number } = {};
  for (const metric of ["views", "reach", "shares", "saved"] as const) {
    try {
      const payload = await requestJson<InsightResponse>(
        withQuery(`${GRAPH}/${mediaId}/insights`, { metric, access_token: accessToken }),
        { platform: "Instagram" },
      );
      const value = payload.data?.[0]?.values?.[0]?.value ?? payload.data?.[0]?.total_value?.value;
      if (typeof value === "number") {
        if (metric === "saved") out.saves = value;
        else out[metric] = value;
      }
    } catch {
      // Metric not available for this media type (for example shares on a carousel).
      if (metric === "shares") {
        notes.push("Some Instagram posts do not report share counts.");
      }
    }
  }
  return out;
}
