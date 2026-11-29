import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, MetricRow, PlatformAdapter, TokenSet } from "./types.ts";

const GRAPH = "https://graph.facebook.com/v20.0";
const AUTHORIZE_URL = "https://www.facebook.com/v20.0/dialog/oauth";

const SCOPES = ["pages_show_list", "pages_read_engagement", "read_insights", "business_management"];

interface FbPage {
  id: string;
  name?: string;
  access_token?: string;
  fan_count?: number;
  followers_count?: number;
  picture?: { data?: { url?: string } };
}

interface FbPost {
  id: string;
  message?: string;
  created_time?: string;
  permalink_url?: string;
  full_picture?: string;
  shares?: { count?: number };
  reactions?: { summary?: { total_count?: number } };
  comments?: { summary?: { total_count?: number } };
}

interface InsightSeries {
  name?: string;
  values?: { value?: number; end_time?: string }[];
}

export const facebookAdapter: PlatformAdapter = {
  id: "facebook",
  name: "Facebook",
  glyph: "FB",
  color: "#1877F2",
  accessTier: "self-serve (Meta app review for page insights)",
  revenueAccess: "partial",
  revenueNote:
    "Page monetisation figures need the facebook_page_monetization_insights permission, which Meta grants only to approved partners. Pulseboard never estimates Facebook revenue.",
  notes:
    "Connects a Facebook Page the user administers and reads Page Insights (impressions, engagement, views) plus recent posts. Personal profiles are not accessible through the Graph API.",
  setupDocsUrl: "https://developers.facebook.com/docs/graph-api/reference/page/insights/",
  requiredEnv: ["META_APP_ID", "META_APP_SECRET"],
  get configured() {
    return hasCreds("META_APP_ID", "META_APP_SECRET");
  },
  capabilities: ["views", "reach", "engagement", "reactions", "comments", "shares", "followers", "content"],
  unavailable: [
    {
      metric: "subscribers",
      reason: "Facebook Pages have followers, not subscribers.",
    },
    {
      metric: "watchMinutes",
      reason: "Video watch time requires the separate Video Insights endpoints and partner access.",
    },
    {
      metric: "revenue",
      reason: "Monetisation insights require Meta partner approval.",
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
    const shortLived = await requestJson<{ access_token?: string }>(
      withQuery(`${GRAPH}/oauth/access_token`, {
        client_id: optionalEnv("META_APP_ID"),
        client_secret: optionalEnv("META_APP_SECRET"),
        redirect_uri: redirectUri,
        code,
      }),
      { platform: "Meta" },
    );
    if (!shortLived.access_token) throw platformUnavailable("Meta did not return an access token.");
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
      accessToken: longLived.access_token ?? shortLived.access_token,
      refreshToken: null,
      expiresAt: longLived.expires_in ? new Date(Date.now() + longLived.expires_in * 1000) : null,
      scopes: SCOPES,
    };
  },

  async refresh(): Promise<TokenSet> {
    throw platformUnavailable(
      "Facebook page tokens cannot be refreshed automatically. Reconnect the Page to renew access.",
    );
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const page = await firstPage(token.accessToken);
    return {
      externalId: page.id,
      handle: page.name ?? page.id,
      displayName: page.name ?? "Facebook Page",
      avatarUrl: page.picture?.data?.url ?? null,
      followerCount: page.followers_count ?? page.fan_count ?? null,
      metadata: { pageAccessToken: page.access_token ?? null, fanCount: page.fan_count ?? 0 },
    };
  },

  async collect({ accessToken, externalId, from, to }): Promise<Collected> {
    const notes: string[] = [];
    const daily = new Map<string, MetricRow>();

    const metrics = [
      { name: "page_impressions", key: "impressions" as keyof MetricRow },
      { name: "page_post_engagements", key: "engagement" as keyof MetricRow },
      { name: "page_views_total", key: "profileViews" as keyof MetricRow },
      { name: "page_fan_adds", key: "followersDelta" as keyof MetricRow },
    ];

    for (const metric of metrics) {
      try {
        const payload = await requestJson<{ data?: InsightSeries[] }>(
          withQuery(`${GRAPH}/${externalId}/insights`, {
            metric: metric.name,
            period: "day",
            since: from,
            until: to,
            access_token: accessToken,
          }),
          { platform: "Facebook" },
        );
        for (const series of payload.data ?? []) {
          for (const point of series.values ?? []) {
            const day = (point.end_time ?? "").slice(0, 10);
            if (!day) continue;
            const row = daily.get(day) ?? { day };
            (row as any)[metric.key] = Number(point.value ?? 0);
            daily.set(day, row);
          }
        }
      } catch (error) {
        notes.push(`${metric.name} unavailable: ${error instanceof Error ? error.message : "refused"}`);
      }
    }

    for (const row of daily.values()) {
      row.views = row.impressions ?? 0;
      row.reach = row.impressions ?? 0;
    }

    const postsPayload = await requestJson<{ data?: FbPost[] }>(
      withQuery(`${GRAPH}/${externalId}/posts`, {
        fields:
          "id,message,created_time,permalink_url,full_picture,shares,reactions.summary(total_count).limit(0),comments.summary(total_count).limit(0)",
        limit: 40,
        access_token: accessToken,
      }),
      { platform: "Facebook" },
    );

    const content: CollectedContent[] = (postsPayload.data ?? []).map((post) => ({
      externalId: post.id,
      title: post.message?.split("\n")[0]?.slice(0, 140) || "Facebook post",
      thumbnailUrl: post.full_picture ?? null,
      permalink: post.permalink_url ?? null,
      kind: "post",
      publishedAt: post.created_time ?? new Date().toISOString(),
      views: 0,
      likes: post.reactions?.summary?.total_count ?? 0,
      comments: post.comments?.summary?.total_count ?? 0,
      shares: post.shares?.count ?? 0,
    }));

    let followers: number | undefined;
    try {
      const page = await requestJson<{ followers_count?: number; fan_count?: number }>(
        withQuery(`${GRAPH}/${externalId}`, {
          fields: "followers_count,fan_count",
          access_token: accessToken,
        }),
        { platform: "Facebook" },
      );
      followers = page.followers_count ?? page.fan_count;
    } catch {
      notes.push("Page follower count unavailable.");
    }

    return {
      daily: [...daily.values()],
      snapshot: { day: to, followers },
      content,
      notes: notes.length ? [...new Set(notes)].join(" ") : undefined,
    };
  },
};

async function firstPage(accessToken: string): Promise<FbPage> {
  const payload = await requestJson<{ data?: FbPage[] }>(
    withQuery(`${GRAPH}/me/accounts`, {
      fields: "id,name,access_token,fan_count,followers_count,picture{url}",
      limit: 25,
      access_token: accessToken,
    }),
    { platform: "Facebook" },
  );
  const page = payload.data?.[0];
  if (!page) {
    throw platformUnavailable(
      "No Facebook Page found for this account. You must be an admin of at least one Page to connect Facebook.",
    );
  }
  return page;
}
