import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, MetricRow, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://threads.net/oauth/authorize";
const TOKEN_URL = "https://graph.threads.net/oauth/access_token";
const LONG_LIVED_URL = "https://graph.threads.net/access_token";
const API = "https://graph.threads.net/v1.0";

const SCOPES = ["threads_basic", "threads_insights"];

interface ThreadsToken {
  access_token?: string;
  expires_in?: number;
  error_message?: string;
  error?: { message?: string };
}

interface ThreadsProfile {
  id: string;
  username?: string;
  name?: string;
  threads_profile_picture_url?: string;
  threads_biography?: string;
}

interface ThreadsInsight {
  name?: string;
  values?: { value?: number }[];
  total_value?: { value?: number };
}

interface ThreadsPost {
  id: string;
  text?: string;
  permalink?: string;
  timestamp?: string;
  media_type?: string;
  media_product_type?: string;
}

export const threadsAdapter: PlatformAdapter = {
  id: "threads",
  name: "Threads",
  glyph: "TH",
  color: "#B8BEC9",
  accessTier: "self-serve",
  revenueAccess: "unavailable",
  revenueNote:
    "Threads Insights does not include monetisation data, so revenue is reported as unavailable.",
  notes:
    "Uses the Threads API with threads_basic and threads_insights scopes for follower counts, post list and per-post views/likes/replies.",
  setupDocsUrl: "https://developers.facebook.com/docs/threads",
  requiredEnv: ["THREADS_APP_ID", "THREADS_APP_SECRET"],
  get configured() {
    return hasCreds("THREADS_APP_ID", "THREADS_APP_SECRET");
  },
  capabilities: ["views", "likes", "comments", "shares", "followers", "content"],
  unavailable: [
    {
      metric: "revenue",
      reason: "Threads has no monetisation API.",
    },
    {
      metric: "subscribers",
      reason: "Threads counts followers, not subscribers.",
    },
    {
      metric: "watchMinutes",
      reason: "Threads does not report watch time.",
    },
    {
      metric: "profileViews",
      reason: "Profile visits are not part of Threads Insights.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_id: optionalEnv("THREADS_APP_ID"),
      redirect_uri: redirectUri,
      response_type: "code",
      scope: SCOPES.join(","),
      state,
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const shortLived = await requestJson<ThreadsToken>(TOKEN_URL, {
      method: "POST",
      platform: "Threads",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        client_id: optionalEnv("THREADS_APP_ID"),
        client_secret: optionalEnv("THREADS_APP_SECRET"),
        grant_type: "authorization_code",
        redirect_uri: redirectUri,
        code,
      }),
    });
    if (!shortLived.access_token) {
      throw platformUnavailable(
        `Threads: ${shortLived.error_message ?? shortLived.error?.message ?? "no access token"}`,
      );
    }
    const longLived = await requestJson<ThreadsToken>(
      withQuery(LONG_LIVED_URL, {
        grant_type: "th_exchange_token",
        client_secret: optionalEnv("THREADS_APP_SECRET"),
        access_token: shortLived.access_token,
      }),
      { platform: "Threads" },
    );
    return {
      accessToken: longLived.access_token ?? shortLived.access_token,
      refreshToken: null,
      expiresAt: longLived.expires_in ? new Date(Date.now() + longLived.expires_in * 1000) : null,
      scopes: SCOPES,
    };
  },

  async refresh(token: ThreadsToken & TokenSet): Promise<TokenSet> {
    // Threads long-lived tokens are refreshed in place with the same access token.
    const payload = await requestJson<ThreadsToken>(
      withQuery(LONG_LIVED_URL, { grant_type: "th_refresh_token", access_token: token.accessToken }),
      { platform: "Threads" },
    );
    if (!payload.access_token) throw platformUnavailable("Threads authorisation expired. Reconnect the account.");
    return {
      accessToken: payload.access_token,
      refreshToken: null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const profile = await requestJson<ThreadsProfile>(
      withQuery(`${API}/me`, {
        fields: "id,username,name,threads_profile_picture_url,threads_biography",
        access_token: token.accessToken,
      }),
      { platform: "Threads" },
    );
    if (!profile.id) throw platformUnavailable("Threads did not return an account for this authorisation.");
    return {
      externalId: profile.id,
      handle: profile.username ? `@${profile.username}` : profile.id,
      displayName: profile.name ?? profile.username ?? "Threads account",
      avatarUrl: profile.threads_profile_picture_url ?? null,
      followerCount: null,
      metadata: { biography: profile.threads_biography ?? "" },
    };
  },

  async collect({ accessToken, externalId, from, to }): Promise<Collected> {
    const notes: string[] = [];
    const daily = new Map<string, MetricRow>();

    for (const metric of ["views", "likes", "replies", "reposts", "quotes"] as const) {
      try {
        const payload = await requestJson<{ data?: ThreadsInsight[] }>(
          withQuery(`${API}/${externalId}/threads_insights`, {
            metric,
            since: from,
            until: to,
            access_token: accessToken,
          }),
          { platform: "Threads" },
        );
        const series = payload.data?.[0];
        const value = series?.total_value?.value ?? series?.values?.[0]?.value;
        if (typeof value === "number") {
          // Threads returns a window total for these metrics rather than a daily breakdown.
          const day = to;
          const row = daily.get(day) ?? { day };
          if (metric === "views") row.views = value;
          else if (metric === "likes") row.likes = value;
          else if (metric === "replies") row.comments = value;
          else if (metric === "reposts" || metric === "quotes") {
            row.shares = (row.shares ?? 0) + value;
          }
          daily.set(day, row);
        }
      } catch (error) {
        notes.push(`${metric} unavailable: ${error instanceof Error ? error.message : "refused"}`);
      }
    }

    let followers: number | undefined;
    try {
      const payload = await requestJson<{ data?: ThreadsInsight[] }>(
        withQuery(`${API}/${externalId}/threads_insights`, {
          metric: "followers_count",
          access_token: accessToken,
        }),
        { platform: "Threads" },
      );
      followers = payload.data?.[0]?.total_value?.value;
    } catch {
      notes.push("Follower count unavailable.");
    }

    const postsPayload = await requestJson<{ data?: ThreadsPost[] }>(
      withQuery(`${API}/${externalId}/threads`, {
        fields: "id,text,permalink,timestamp,media_type,media_product_type",
        limit: 40,
        access_token: accessToken,
      }),
      { platform: "Threads" },
    );

    const content: CollectedContent[] = [];
    for (const post of postsPayload.data ?? []) {
      let views = 0;
      let likes = 0;
      let replies = 0;
      let reposts = 0;
      for (const [metric, key] of [
        ["views", "views"],
        ["likes", "likes"],
        ["replies", "replies"],
        ["reposts", "reposts"],
      ] as const) {
        try {
          const payload = await requestJson<{ data?: ThreadsInsight[] }>(
            withQuery(`${API}/${post.id}/insights`, { metric, access_token: accessToken }),
            { platform: "Threads" },
          );
          const value = payload.data?.[0]?.total_value?.value ?? payload.data?.[0]?.values?.[0]?.value ?? 0;
          if (key === "views") views = value;
          else if (key === "likes") likes = value;
          else if (key === "replies") replies = value;
          else reposts = value;
        } catch {
          // Post-level insights are not available for every media type.
        }
      }
      content.push({
        externalId: post.id,
        title: post.text?.split("\n")[0]?.slice(0, 140) || "Threads post",
        thumbnailUrl: null,
        permalink: post.permalink ?? null,
        kind: (post.media_product_type ?? post.media_type ?? "post").toLowerCase(),
        publishedAt: post.timestamp ?? new Date().toISOString(),
        views,
        likes,
        comments: replies,
        shares: reposts,
      });
    }

    return {
      daily: [...daily.values()],
      snapshot: { day: to, followers },
      content,
      notes: notes.length ? [...new Set(notes)].join(" ") : undefined,
    };
  },
};
