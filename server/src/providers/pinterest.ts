import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { basicAuth, formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, MetricRow, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://www.pinterest.com/oauth/";
const TOKEN_URL = "https://api.pinterest.com/v5/oauth/token";
const API = "https://api.pinterest.com/v5";

const SCOPES = ["boards:read", "pins:read", "user_accounts:read"];

interface PinterestToken {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
  refresh_token_expires_in?: number;
  scope?: string;
  message?: string;
}

interface PinterestUser {
  username?: string;
  profile_image?: string;
  follower_count?: number;
  following_count?: number;
  monthly_views?: number;
  pin_count?: number;
  about?: string;
}

interface PinterestPin {
  id: string;
  title?: string;
  description?: string;
  created_at?: string;
  link?: string;
  alt_text?: string;
  media?: { images?: Record<string, { url?: string }> };
}

interface PinAnalytics {
  all?: {
    summary_metrics?: Record<string, number>;
    daily_metrics?: { date?: string; metrics?: Record<string, number> }[];
  };
}

export const pinterestAdapter: PlatformAdapter = {
  id: "pinterest",
  name: "Pinterest",
  glyph: "PT",
  color: "#E60023",
  accessTier: "self-serve (app review for analytics)",
  revenueAccess: "unavailable",
  revenueNote:
    "Pinterest does not expose creator earnings through the v5 API, so revenue is reported as unavailable.",
  notes:
    "Uses Pinterest OAuth and the v5 API for account totals, pins and per-pin analytics (impressions, saves, clicks).",
  setupDocsUrl: "https://developers.pinterest.com/docs/api/v5/",
  requiredEnv: ["PINTEREST_CLIENT_ID", "PINTEREST_CLIENT_SECRET"],
  get configured() {
    return hasCreds("PINTEREST_CLIENT_ID", "PINTEREST_CLIENT_SECRET");
  },
  capabilities: ["views", "impressions", "followers", "saves", "content"],
  unavailable: [
    {
      metric: "likes",
      reason: "Pinterest removed the like metric from the v5 API; reactions are reported as saves.",
    },
    {
      metric: "comments",
      reason: "Comment counts are not part of the public Pinterest API.",
    },
    {
      metric: "shares",
      reason: "Pinterest reports outbound clicks rather than shares.",
    },
    {
      metric: "subscribers",
      reason: "Pinterest counts followers, not subscribers.",
    },
    {
      metric: "revenue",
      reason: "No Pinterest API returns creator revenue.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_id: optionalEnv("PINTEREST_CLIENT_ID"),
      redirect_uri: redirectUri,
      response_type: "code",
      scope: SCOPES.join(","),
      state,
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const payload = await requestJson<PinterestToken>(TOKEN_URL, {
      method: "POST",
      platform: "Pinterest",
      headers: {
        "content-type": "application/x-www-form-urlencoded",
        authorization: basicAuth(
          optionalEnv("PINTEREST_CLIENT_ID") ?? "",
          optionalEnv("PINTEREST_CLIENT_SECRET") ?? "",
        ),
      },
      body: formBody({ grant_type: "authorization_code", code, redirect_uri: redirectUri }),
    });
    if (!payload.access_token) throw platformUnavailable(`Pinterest: ${payload.message ?? "no access token"}`);
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: (payload.scope ?? "").split(",").filter(Boolean),
    };
  },

  async refresh(token: TokenSet): Promise<TokenSet> {
    if (!token.refreshToken) throw platformUnavailable("Pinterest authorisation expired. Reconnect the account.");
    const payload = await requestJson<PinterestToken>(TOKEN_URL, {
      method: "POST",
      platform: "Pinterest",
      headers: {
        "content-type": "application/x-www-form-urlencoded",
        authorization: basicAuth(
          optionalEnv("PINTEREST_CLIENT_ID") ?? "",
          optionalEnv("PINTEREST_CLIENT_SECRET") ?? "",
        ),
      },
      body: formBody({ grant_type: "refresh_token", refresh_token: token.refreshToken }),
    });
    if (!payload.access_token) throw platformUnavailable("Pinterest authorisation expired. Reconnect the account.");
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? token.refreshToken,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const user = await requestJson<PinterestUser>(`${API}/user_account`, {
      platform: "Pinterest",
      headers: { authorization: `Bearer ${token.accessToken}` },
    });
    if (!user.username) throw platformUnavailable("Pinterest did not return an account for this authorisation.");
    return {
      externalId: user.username,
      handle: `@${user.username}`,
      displayName: user.username,
      avatarUrl: user.profile_image ?? null,
      followerCount: user.follower_count ?? null,
      metadata: {
        monthlyViews: user.monthly_views ?? 0,
        pinCount: user.pin_count ?? 0,
        followingCount: user.following_count ?? 0,
      },
    };
  },

  async collect({ accessToken, from, to }): Promise<Collected> {
    const auth = { authorization: `Bearer ${accessToken}` };
    const notes: string[] = [];

    let user: PinterestUser | null = null;
    try {
      user = await requestJson<PinterestUser>(`${API}/user_account`, { platform: "Pinterest", headers: auth });
    } catch (error) {
      notes.push(`Account totals unavailable: ${error instanceof Error ? error.message : "refused"}`);
    }

    // Account-level analytics provide impressions and saves per day when the app has analytics access.
    const daily = new Map<string, MetricRow>();
    try {
      const analytics = await requestJson<{
        all?: { daily_metrics?: { date?: string; metrics?: Record<string, number> }[] };
      }>(
        withQuery(`${API}/user_account/analytics`, {
          start_date: from,
          end_date: to,
          metric_types: "IMPRESSION,SAVE,PIN_CLICK,ENGAGEMENT",
        }),
        { platform: "Pinterest", headers: auth },
      );
      for (const point of analytics.all?.daily_metrics ?? []) {
        const day = point.date;
        if (!day) continue;
        const metrics = point.metrics ?? {};
        const impressions = Number(metrics.IMPRESSION ?? 0);
        const engagement = Number(metrics.ENGAGEMENT ?? metrics.PIN_CLICK ?? 0);
        daily.set(day, {
          day,
          views: impressions,
          impressions,
          saves: Number(metrics.SAVE ?? 0),
          engagement,
          profileViews: Number(metrics.PIN_CLICK ?? 0),
        });
      }
    } catch (error) {
      notes.push(
        `Daily analytics unavailable: ${error instanceof Error ? error.message : "the app may lack analytics access"}`,
      );
    }

    const pinsPayload = await requestJson<{ items?: PinterestPin[] }>(
      withQuery(`${API}/pins`, { page_size: 50 }),
      { platform: "Pinterest", headers: auth },
    );

    const content: CollectedContent[] = [];
    for (const pin of (pinsPayload.items ?? []).slice(0, 25)) {
      let views = 0;
      let saves = 0;
      try {
        const stats = await requestJson<PinAnalytics>(
          withQuery(`${API}/pins/${pin.id}/analytics`, {
            start_date: from,
            end_date: to,
            metric_types: "IMPRESSION,SAVE,PIN_CLICK,OUTBOUND_CLICK",
          }),
          { platform: "Pinterest", headers: auth },
        );
        const summary = stats.all?.summary_metrics ?? {};
        views = Number(summary.IMPRESSION ?? 0);
        saves = Number(summary.SAVE ?? 0);
      } catch {
        // Pins created outside the analytics window legitimately have no data.
      }
      const images = pin.media?.images ?? {};
      content.push({
        externalId: pin.id,
        title: pin.title?.trim() || pin.description?.split("\n")[0]?.slice(0, 140) || "Pinterest pin",
        thumbnailUrl: images["400x300"]?.url ?? images["600x"]?.url ?? images.original?.url ?? null,
        permalink: pin.link ?? `https://www.pinterest.com/pin/${pin.id}/`,
        kind: "pin",
        publishedAt: pin.created_at ?? new Date().toISOString(),
        views,
        saves,
      });
    }

    return {
      daily: [...daily.values()],
      snapshot: { day: to, followers: user?.follower_count ?? undefined },
      content,
      notes: notes.length ? [...new Set(notes)].join(" ") : undefined,
    };
  },
};
