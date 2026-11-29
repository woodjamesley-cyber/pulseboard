import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://id.twitch.tv/oauth2/authorize";
const TOKEN_URL = "https://id.twitch.tv/oauth2/token";
const HELIX = "https://api.twitch.tv/helix";

const SCOPES = ["user:read:email", "moderator:read:followers"];

interface TwitchToken {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
  scope?: string[];
  message?: string;
}

interface TwitchUser {
  id: string;
  login: string;
  display_name: string;
  profile_image_url?: string;
  description?: string;
}

interface TwitchVideo {
  id: string;
  title?: string;
  created_at?: string;
  url?: string;
  thumbnail_url?: string;
  view_count?: number;
  duration?: string;
  type?: string;
}

export const twitchAdapter: PlatformAdapter = {
  id: "twitch",
  name: "Twitch",
  glyph: "TW",
  color: "#9146FF",
  accessTier: "self-serve",
  revenueAccess: "unavailable",
  revenueNote:
    "Twitch does not publish per-creator revenue through the Helix API. Subscriptions, Bits and ad revenue stay in the Twitch dashboard, so Pulseboard reports revenue as unavailable.",
  notes:
    "Uses Twitch OAuth and Helix for channel identity, follower totals and recent broadcasts. Twitch exposes no daily analytics endpoint, so history builds from captured snapshots.",
  setupDocsUrl: "https://dev.twitch.tv/docs/api/",
  requiredEnv: ["TWITCH_CLIENT_ID", "TWITCH_CLIENT_SECRET"],
  get configured() {
    return hasCreds("TWITCH_CLIENT_ID", "TWITCH_CLIENT_SECRET");
  },
  capabilities: ["followers", "videoViews", "content", "streams"],
  unavailable: [
    {
      metric: "views",
      reason:
        "Twitch does not expose channel-level view totals. Views are reported per VOD and summed across recent broadcasts.",
    },
    {
      metric: "likes",
      reason: "Twitch has no like metric.",
    },
    {
      metric: "comments",
      reason: "Chat is not a countable comment metric in the Helix API.",
    },
    {
      metric: "revenue",
      reason: "No public Twitch API returns revenue.",
    },
    {
      metric: "subscribers",
      reason: "Subscriber counts require the channel:read:subscriptions scope and are not part of this integration.",
    },
    {
      metric: "impressions",
      reason: "Twitch does not publish impression data to creators.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_id: optionalEnv("TWITCH_CLIENT_ID"),
      redirect_uri: redirectUri,
      response_type: "code",
      scope: SCOPES.join(" "),
      state,
      force_verify: "true",
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const payload = await requestJson<TwitchToken>(TOKEN_URL, {
      method: "POST",
      platform: "Twitch",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        client_id: optionalEnv("TWITCH_CLIENT_ID"),
        client_secret: optionalEnv("TWITCH_CLIENT_SECRET"),
        code,
        grant_type: "authorization_code",
        redirect_uri: redirectUri,
      }),
    });
    if (!payload.access_token) throw platformUnavailable(`Twitch: ${payload.message ?? "no access token"}`);
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: payload.scope ?? SCOPES,
    };
  },

  async refresh(token: TokenSet): Promise<TokenSet> {
    if (!token.refreshToken) throw platformUnavailable("Twitch authorisation expired. Reconnect the channel.");
    const payload = await requestJson<TwitchToken>(TOKEN_URL, {
      method: "POST",
      platform: "Twitch",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        client_id: optionalEnv("TWITCH_CLIENT_ID"),
        client_secret: optionalEnv("TWITCH_CLIENT_SECRET"),
        grant_type: "refresh_token",
        refresh_token: token.refreshToken,
      }),
    });
    if (!payload.access_token) throw platformUnavailable("Twitch authorisation expired. Reconnect the channel.");
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? token.refreshToken,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const payload = await requestJson<{ data?: TwitchUser[] }>(`${HELIX}/users`, {
      platform: "Twitch",
      headers: {
        authorization: `Bearer ${token.accessToken}`,
        "client-id": optionalEnv("TWITCH_CLIENT_ID") ?? "",
      },
    });
    const user = payload.data?.[0];
    if (!user) throw platformUnavailable("Twitch did not return a channel for this authorisation.");
    return {
      externalId: user.id,
      handle: `@${user.login}`,
      displayName: user.display_name,
      avatarUrl: user.profile_image_url ?? null,
      followerCount: null,
      metadata: { login: user.login, description: user.description ?? "" },
    };
  },

  async collect({ accessToken, externalId, to }): Promise<Collected> {
    const headers = {
      authorization: `Bearer ${accessToken}`,
      "client-id": optionalEnv("TWITCH_CLIENT_ID") ?? "",
    };
    const notes: string[] = [];

    let followers: number | undefined;
    try {
      const payload = await requestJson<{ total?: number }>(
        withQuery(`${HELIX}/channels/followers`, { broadcaster_id: externalId, first: 1 }),
        { platform: "Twitch", headers },
      );
      followers = payload.total;
    } catch (error) {
      notes.push(
        `Follower total unavailable: ${error instanceof Error ? error.message : "the moderator scope was not granted"}`,
      );
    }

    const videosPayload = await requestJson<{ data?: TwitchVideo[] }>(
      withQuery(`${HELIX}/videos`, { user_id: externalId, first: 20, type: "archive" }),
      { platform: "Twitch", headers },
    );

    const content: CollectedContent[] = (videosPayload.data ?? []).map((video) => ({
      externalId: video.id,
      title: video.title ?? "Twitch broadcast",
      thumbnailUrl: video.thumbnail_url?.replace("%{width}", "640").replace("%{height}", "360") ?? null,
      permalink: video.url ?? null,
      kind: "stream",
      publishedAt: video.created_at ?? new Date().toISOString(),
      views: video.view_count ?? 0,
      durationSeconds: parseTwitchDuration(video.duration),
    }));

    const totalViews = content.reduce((sum, item) => sum + (item.views ?? 0), 0);

    return {
      snapshot: { day: to, views: totalViews, videoViews: totalViews, followers },
      content,
      notes: [
        "Twitch exposes no daily history; totals cover the 20 most recent broadcasts and build from captured snapshots.",
        ...notes,
      ].join(" "),
    };
  },
};

function parseTwitchDuration(value: string | undefined): number | null {
  if (!value) return null;
  const match = /^(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?$/.exec(value);
  if (!match) return null;
  return Number(match[1] ?? 0) * 3600 + Number(match[2] ?? 0) * 60 + Number(match[3] ?? 0);
}
