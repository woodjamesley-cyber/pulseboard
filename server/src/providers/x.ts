import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { basicAuth, formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, CollectedContent, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://twitter.com/i/oauth2/authorize";
const TOKEN_URL = "https://api.twitter.com/2/oauth2/token";
const API = "https://api.twitter.com/2";

const SCOPES = ["tweet.read", "users.read", "offline.access"];

interface XToken {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
  scope?: string;
  error?: string;
  error_description?: string;
}

interface XUser {
  id: string;
  name?: string;
  username?: string;
  profile_image_url?: string;
  public_metrics?: {
    followers_count?: number;
    following_count?: number;
    tweet_count?: number;
    listed_count?: number;
  };
}

interface XTweet {
  id: string;
  text?: string;
  created_at?: string;
  attachments?: { media_keys?: string[] };
  public_metrics?: {
    retweet_count?: number;
    reply_count?: number;
    like_count?: number;
    quote_count?: number;
    impression_count?: number;
  };
}

interface XMedia {
  media_key: string;
  type?: string;
  url?: string;
  preview_image_url?: string;
}

export const xAdapter: PlatformAdapter = {
  id: "x",
  name: "X (Twitter)",
  glyph: "X",
  color: "#E7E9EA",
  accessTier: "self-serve, paid API tier required for reads",
  revenueAccess: "unavailable",
  revenueNote:
    "X Ads revenue sharing is not exposed through the X API. Ads and creator payouts are only visible in X's own analytics.",
  notes:
    "Uses OAuth 2.0 with PKCE. Reading posts and metrics requires an X API plan with read access; without one the API returns 403 and Pulseboard shows that message rather than inventing numbers.",
  setupDocsUrl: "https://developer.x.com/en/docs/authentication/oauth-2-0",
  requiredEnv: ["X_CLIENT_ID", "X_CLIENT_SECRET"],
  get configured() {
    return hasCreds("X_CLIENT_ID", "X_CLIENT_SECRET");
  },
  capabilities: ["followers", "likes", "comments", "shares", "impressions", "content"],
  unavailable: [
    {
      metric: "revenue",
      reason: "No X API returns creator revenue.",
    },
    {
      metric: "subscribers",
      reason: "X counts followers, not subscribers.",
    },
    {
      metric: "watchMinutes",
      reason: "Video watch time is not part of the public X API.",
    },
    {
      metric: "profileViews",
      reason: "Profile visits are only visible inside X Analytics.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri, codeChallenge }) {
    return withQuery(AUTHORIZE_URL, {
      response_type: "code",
      client_id: optionalEnv("X_CLIENT_ID"),
      redirect_uri: redirectUri,
      scope: SCOPES.join(" "),
      state,
      code_challenge: codeChallenge,
      code_challenge_method: "S256",
    });
  },

  async exchangeCode({ code, redirectUri, codeVerifier }): Promise<TokenSet> {
    const payload = await requestJson<XToken>(TOKEN_URL, {
      method: "POST",
      platform: "X",
      headers: {
        "content-type": "application/x-www-form-urlencoded",
        authorization: basicAuth(optionalEnv("X_CLIENT_ID") ?? "", optionalEnv("X_CLIENT_SECRET") ?? ""),
      },
      body: formBody({
        code,
        grant_type: "authorization_code",
        redirect_uri: redirectUri,
        code_verifier: codeVerifier ?? undefined,
        client_id: optionalEnv("X_CLIENT_ID"),
      }),
    });
    if (!payload.access_token) {
      throw platformUnavailable(`X: ${payload.error_description ?? payload.error ?? "no access token"}`);
    }
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: (payload.scope ?? "").split(" ").filter(Boolean),
    };
  },

  async refresh(token: TokenSet): Promise<TokenSet> {
    if (!token.refreshToken) throw platformUnavailable("X authorisation expired. Reconnect the account.");
    const payload = await requestJson<XToken>(TOKEN_URL, {
      method: "POST",
      platform: "X",
      headers: {
        "content-type": "application/x-www-form-urlencoded",
        authorization: basicAuth(optionalEnv("X_CLIENT_ID") ?? "", optionalEnv("X_CLIENT_SECRET") ?? ""),
      },
      body: formBody({ grant_type: "refresh_token", refresh_token: token.refreshToken }),
    });
    if (!payload.access_token) throw platformUnavailable("X authorisation expired. Reconnect the account.");
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? token.refreshToken,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const payload = await requestJson<{ data?: XUser }>(
      withQuery(`${API}/users/me`, {
        "user.fields": "public_metrics,profile_image_url,username,name",
      }),
      { platform: "X", headers: { authorization: `Bearer ${token.accessToken}` } },
    );
    const user = payload.data;
    if (!user) throw platformUnavailable("X did not return an account for this authorisation.");
    return {
      externalId: user.id,
      handle: user.username ? `@${user.username}` : user.id,
      displayName: user.name ?? user.username ?? "X account",
      avatarUrl: user.profile_image_url?.replace("_normal", "_400x400") ?? null,
      followerCount: user.public_metrics?.followers_count ?? null,
      metadata: {
        tweetCount: user.public_metrics?.tweet_count ?? 0,
        followingCount: user.public_metrics?.following_count ?? 0,
      },
    };
  },

  async collect({ accessToken, externalId, to }): Promise<Collected> {
    const payload = await requestJson<{
      data?: XTweet[];
      includes?: { media?: XMedia[] };
    }>(
      withQuery(`${API}/users/${externalId}/tweets`, {
        max_results: 100,
        "tweet.fields": "created_at,public_metrics,attachments,text",
        expansions: "attachments.media_keys",
        "media.fields": "preview_image_url,url,type",
      }),
      { platform: "X", headers: { authorization: `Bearer ${accessToken}` } },
    );

    const media = new Map((payload.includes?.media ?? []).map((item) => [item.media_key, item]));
    const content: CollectedContent[] = (payload.data ?? []).map((tweet) => {
      const key = tweet.attachments?.media_keys?.[0];
      const attachment = key ? media.get(key) : undefined;
      return {
        externalId: tweet.id,
        title: tweet.text?.split("\n")[0]?.slice(0, 140) || "X post",
        thumbnailUrl: attachment?.preview_image_url ?? attachment?.url ?? null,
        permalink: `https://x.com/i/web/status/${tweet.id}`,
        kind: "post",
        publishedAt: tweet.created_at ?? new Date().toISOString(),
        views: tweet.public_metrics?.impression_count ?? 0,
        likes: tweet.public_metrics?.like_count ?? 0,
        comments: tweet.public_metrics?.reply_count ?? 0,
        shares:
          (tweet.public_metrics?.retweet_count ?? 0) + (tweet.public_metrics?.quote_count ?? 0),
      };
    });

    const totals = content.reduce(
      (acc, item) => ({
        views: acc.views + (item.views ?? 0),
        likes: acc.likes + (item.likes ?? 0),
        comments: acc.comments + (item.comments ?? 0),
        shares: acc.shares + (item.shares ?? 0),
      }),
      { views: 0, likes: 0, comments: 0, shares: 0 },
    );

    const profile = await xAdapter.profile({ accessToken });

    return {
      snapshot: {
        day: to,
        views: totals.views,
        likes: totals.likes,
        comments: totals.comments,
        shares: totals.shares,
        followers: profile.followerCount ?? undefined,
        engagement: totals.likes + totals.comments + totals.shares,
      },
      content,
      notes:
        "X provides no daily analytics endpoint. Totals cover the most recent posts returned by the X API and build from captured snapshots.",
    };
  },
};
