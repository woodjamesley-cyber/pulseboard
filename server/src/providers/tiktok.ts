import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://www.tiktok.com/v2/auth/authorize/";
const TOKEN_URL = "https://open.tiktokapis.com/v2/oauth/token/";
const API = "https://open.tiktokapis.com/v2";

/** Scopes requested from TikTok Login Kit. Revenue scopes are not part of any public scope set. */
const SCOPES = ["user.info.basic", "user.info.stats", "video.list"];

interface TikTokEnvelope<T> {
  data?: T;
  error?: { code?: string; message?: string; log_id?: string };
}

interface TikTokToken {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
  refresh_expires_in?: number;
  scope?: string;
  open_id?: string;
  error?: string;
  error_description?: string;
}

interface TikTokUser {
  open_id?: string;
  union_id?: string;
  avatar_url?: string;
  display_name?: string;
  follower_count?: number;
  following_count?: number;
  likes_count?: number;
  video_count?: number;
}

interface TikTokVideo {
  id?: string;
  title?: string;
  video_description?: string;
  cover_image_url?: string;
  share_url?: string;
  create_time?: number;
  view_count?: number;
  like_count?: number;
  comment_count?: number;
  share_count?: number;
  duration?: number;
}

function assertOk<T>(envelope: TikTokEnvelope<T>, what: string): T {
  const code = envelope.error?.code;
  if (code && code !== "ok") {
    throw platformUnavailable(`TikTok ${what} failed: ${envelope.error?.message ?? code}`);
  }
  return (envelope.data ?? {}) as T;
}

export const tiktokAdapter: PlatformAdapter = {
  id: "tiktok",
  name: "TikTok",
  glyph: "TT",
  color: "#25F4EE",
  accessTier: "self-serve (app review for production scopes)",
  revenueAccess: "unavailable",
  revenueNote:
    "TikTok does not expose creator payout or Creator Rewards revenue through the Display API. Pulseboard shows revenue as unavailable instead of estimating it.",
  notes:
    "Uses Login Kit for OAuth and the Display API for profile statistics and the creator's video list. TikTok returns lifetime totals and per-video counts, not a daily history, so history builds from the snapshots Pulseboard captures on each sync.",
  setupDocsUrl: "https://developers.tiktok.com/doc/login-kit-web",
  requiredEnv: ["TIKTOK_CLIENT_KEY", "TIKTOK_CLIENT_SECRET"],
  get configured() {
    return hasCreds("TIKTOK_CLIENT_KEY", "TIKTOK_CLIENT_SECRET");
  },
  capabilities: ["followers", "likes", "videoViews", "content", "shares", "comments"],
  unavailable: [
    {
      metric: "views",
      reason:
        "TikTok does not report profile-level view totals. Views are reported per video and summed across the creator's recent videos.",
    },
    {
      metric: "profileViews",
      reason: "Profile visits are not exposed by the TikTok Display API.",
    },
    {
      metric: "reach",
      reason: "Reach is only shown inside TikTok Analytics; no public API returns it.",
    },
    {
      metric: "watchMinutes",
      reason: "Watch time is not part of the Display API response.",
    },
    {
      metric: "revenue",
      reason: "Creator Rewards and payout totals have no public API.",
    },
    {
      metric: "subscribers",
      reason: "TikTok has followers, not subscribers.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_key: optionalEnv("TIKTOK_CLIENT_KEY"),
      scope: SCOPES.join(","),
      response_type: "code",
      redirect_uri: redirectUri,
      state,
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const payload = await requestJson<TikTokToken>(TOKEN_URL, {
      method: "POST",
      platform: "TikTok",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        client_key: optionalEnv("TIKTOK_CLIENT_KEY"),
        client_secret: optionalEnv("TIKTOK_CLIENT_SECRET"),
        code,
        grant_type: "authorization_code",
        redirect_uri: redirectUri,
      }),
    });
    if (!payload.access_token) {
      throw platformUnavailable(
        `TikTok did not return an access token: ${payload.error_description ?? payload.error ?? "unknown error"}`,
      );
    }
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: (payload.scope ?? "").split(",").filter(Boolean),
    };
  },

  async refresh(token: TokenSet): Promise<TokenSet> {
    if (!token.refreshToken) throw platformUnavailable("TikTok authorisation expired. Reconnect the account.");
    const payload = await requestJson<TikTokToken>(TOKEN_URL, {
      method: "POST",
      platform: "TikTok",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        client_key: optionalEnv("TIKTOK_CLIENT_KEY"),
        client_secret: optionalEnv("TIKTOK_CLIENT_SECRET"),
        grant_type: "refresh_token",
        refresh_token: token.refreshToken,
      }),
    });
    if (!payload.access_token) throw platformUnavailable("TikTok authorisation expired. Reconnect the account.");
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? token.refreshToken,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const fields = "open_id,union_id,avatar_url,display_name,follower_count,following_count,likes_count,video_count";
    const envelope = await requestJson<TikTokEnvelope<{ user?: TikTokUser }>>(
      withQuery(`${API}/user/info/`, { fields }),
      { platform: "TikTok", headers: { authorization: `Bearer ${token.accessToken}` } },
    );
    const data = assertOk(envelope, "profile request");
    const user = data.user;
    if (!user?.open_id) throw platformUnavailable("TikTok did not return an account for this authorisation.");
    return {
      externalId: user.open_id,
      handle: user.display_name ?? user.open_id,
      displayName: user.display_name ?? "TikTok account",
      avatarUrl: user.avatar_url ?? null,
      followerCount: user.follower_count ?? null,
      metadata: {
        followingCount: user.following_count ?? 0,
        likesCount: user.likes_count ?? 0,
        videoCount: user.video_count ?? 0,
      },
    };
  },

  async collect({ accessToken, from, to }): Promise<Collected> {
    const auth = { authorization: `Bearer ${accessToken}` };
    const fields =
      "id,title,video_description,cover_image_url,share_url,create_time,view_count,like_count,comment_count,share_count,duration";

    const videos: TikTokVideo[] = [];
    let cursor: number | undefined;
    for (let page = 0; page < 3; page += 1) {
      const envelope = await requestJson<TikTokEnvelope<{ videos?: TikTokVideo[]; cursor?: number; has_more?: boolean }>>(
        withQuery(`${API}/video/list/`, { fields }),
        {
          method: "POST",
          platform: "TikTok",
          headers: { ...auth, "content-type": "application/json" },
          body: JSON.stringify({ max_count: 20, ...(cursor ? { cursor } : {}) }),
        },
      );
      const data = assertOk(envelope, "video list request");
      videos.push(...(data.videos ?? []));
      if (!data.has_more) break;
      cursor = data.cursor;
      if (!cursor) break;
    }

    const profile = await tiktokAdapter.profile({ accessToken });

    const content: CollectedContent[] = videos
      .filter((video) => video.id)
      .map((video) => ({
        externalId: String(video.id),
        title: video.title?.trim() || video.video_description?.trim() || "TikTok video",
        thumbnailUrl: video.cover_image_url ?? null,
        permalink: video.share_url ?? null,
        kind: "video",
        publishedAt: new Date((video.create_time ?? Math.floor(Date.now() / 1000)) * 1000).toISOString(),
        views: video.view_count ?? 0,
        likes: video.like_count ?? 0,
        comments: video.comment_count ?? 0,
        shares: video.share_count ?? 0,
        durationSeconds: video.duration ?? null,
      }));

    const totals = content.reduce(
      (acc, item) => ({
        views: acc.views + (item.views ?? 0),
        likes: acc.likes + (item.likes ?? 0),
        comments: acc.comments + (item.comments ?? 0),
        shares: acc.shares + (item.shares ?? 0),
      }),
      { views: 0, likes: 0, comments: 0, shares: 0 },
    );

    return {
      snapshot: {
        day: to,
        views: totals.views,
        videoViews: totals.views,
        likes: totals.likes,
        comments: totals.comments,
        shares: totals.shares,
        followers: profile.followerCount ?? undefined,
        engagement: totals.likes + totals.comments + totals.shares,
      },
      content,
      notes:
        "TikTok exposes lifetime counts only. Totals here cover the 20–60 most recent videos; daily history is built from the snapshots captured at each sync.",
    };
  },
};
