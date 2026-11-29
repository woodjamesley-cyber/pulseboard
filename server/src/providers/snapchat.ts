import { hasCreds, optionalEnv } from "../env.ts";
import { platformUnavailable } from "../http.ts";
import { formBody, requestJson, withQuery } from "./http.ts";
import type { AccountProfile, Collected, PlatformAdapter, TokenSet } from "./types.ts";

const AUTHORIZE_URL = "https://accounts.snapchat.com/login/oauth2/authorize";
const TOKEN_URL = "https://accounts.snapchat.com/login/oauth2/access_token";
const MARKETING_API = "https://adsapi.snapchat.com/v1";

const SCOPES = ["snapchat-marketing-api"];

interface SnapToken {
  access_token?: string;
  refresh_token?: string;
  expires_in?: number;
  error?: string;
  error_description?: string;
}

interface SnapMe {
  me?: {
    id?: string;
    display_name?: string;
    email?: string;
    created_at?: string;
  };
}

export const snapchatAdapter: PlatformAdapter = {
  id: "snapchat",
  name: "Snapchat",
  glyph: "SC",
  color: "#FFFC00",
  accessTier: "partner approval required",
  revenueAccess: "partial",
  revenueNote:
    "Snapchat Story and Spotlight payouts are only available through Snap's partner programmes and are not part of the Marketing API. Revenue stays unavailable until Snap approves Public Profile analytics for the app.",
  notes:
    "Snapchat's Public Profile analytics API is granted per app after review by Snap. OAuth and account identity work as soon as SNAPCHAT_CLIENT_ID/SECRET are set; profile statistics stay unavailable until Snap approves the app for those endpoints.",
  setupDocsUrl: "https://businesshelp.snapchat.com/s/article/public-profile-api",
  requiredEnv: ["SNAPCHAT_CLIENT_ID", "SNAPCHAT_CLIENT_SECRET"],
  get configured() {
    return hasCreds("SNAPCHAT_CLIENT_ID", "SNAPCHAT_CLIENT_SECRET");
  },
  capabilities: ["identity"],
  unavailable: [
    {
      metric: "views",
      reason: "Public Profile view counts require Snap's approved Public Profile API access.",
    },
    {
      metric: "followers",
      reason: "Follower counts require Snap's approved Public Profile API access.",
    },
    {
      metric: "likes",
      reason: "Snapchat does not publish a public like metric.",
    },
    {
      metric: "comments",
      reason: "Snapchat does not publish comment counts through its APIs.",
    },
    {
      metric: "revenue",
      reason: "Payout data is partner-only and not part of any public Snapchat API.",
    },
  ],
  scopes: SCOPES,

  authorizeUrl({ state, redirectUri }) {
    return withQuery(AUTHORIZE_URL, {
      client_id: optionalEnv("SNAPCHAT_CLIENT_ID"),
      redirect_uri: redirectUri,
      response_type: "code",
      scope: SCOPES.join(" "),
      state,
    });
  },

  async exchangeCode({ code, redirectUri }): Promise<TokenSet> {
    const payload = await requestJson<SnapToken>(TOKEN_URL, {
      method: "POST",
      platform: "Snapchat",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        grant_type: "authorization_code",
        code,
        redirect_uri: redirectUri,
        client_id: optionalEnv("SNAPCHAT_CLIENT_ID"),
        client_secret: optionalEnv("SNAPCHAT_CLIENT_SECRET"),
      }),
    });
    if (!payload.access_token) {
      throw platformUnavailable(
        `Snapchat did not return an access token: ${payload.error_description ?? payload.error ?? "unknown error"}`,
      );
    }
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? null,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: SCOPES,
    };
  },

  async refresh(token: TokenSet): Promise<TokenSet> {
    if (!token.refreshToken) throw platformUnavailable("Snapchat authorisation expired. Reconnect the account.");
    const payload = await requestJson<SnapToken>(TOKEN_URL, {
      method: "POST",
      platform: "Snapchat",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: formBody({
        grant_type: "refresh_token",
        refresh_token: token.refreshToken,
        client_id: optionalEnv("SNAPCHAT_CLIENT_ID"),
        client_secret: optionalEnv("SNAPCHAT_CLIENT_SECRET"),
      }),
    });
    if (!payload.access_token) throw platformUnavailable("Snapchat authorisation expired. Reconnect the account.");
    return {
      accessToken: payload.access_token,
      refreshToken: payload.refresh_token ?? token.refreshToken,
      expiresAt: payload.expires_in ? new Date(Date.now() + payload.expires_in * 1000) : null,
      scopes: token.scopes,
    };
  },

  async profile(token: TokenSet): Promise<AccountProfile> {
    const payload = await requestJson<SnapMe>(`${MARKETING_API}/me`, {
      platform: "Snapchat",
      headers: { authorization: `Bearer ${token.accessToken}` },
    });
    const me = payload.me;
    if (!me?.id) throw platformUnavailable("Snapchat did not return an account for this authorisation.");
    return {
      externalId: me.id,
      handle: me.display_name ?? me.id,
      displayName: me.display_name ?? "Snapchat account",
      avatarUrl: null,
      followerCount: null,
      metadata: { email: me.email ?? null, createdAt: me.created_at ?? null },
    };
  },

  async collect(): Promise<Collected> {
    // Anything else would be invented: Snap does not expose these numbers to unapproved apps.
    throw platformUnavailable(
      "Snapchat Public Profile analytics are not enabled for this app. Snap must approve Public Profile API access before views, followers or revenue can be synced. The account stays connected and this message explains what is missing.",
      { setupDocsUrl: "https://businesshelp.snapchat.com/s/article/public-profile-api" },
    );
  },
};
