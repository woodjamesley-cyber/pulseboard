import type { ProviderEnvKey } from "../env.ts";

export type PlatformId =
  | "tiktok"
  | "youtube"
  | "instagram"
  | "facebook"
  | "twitch"
  | "x"
  | "snapchat"
  | "pinterest"
  | "threads";

export const PLATFORM_IDS: PlatformId[] = [
  "tiktok",
  "youtube",
  "instagram",
  "facebook",
  "twitch",
  "x",
  "snapchat",
  "pinterest",
  "threads",
];

export function isPlatformId(value: string): value is PlatformId {
  return (PLATFORM_IDS as string[]).includes(value);
}

export type RevenueAccess = "reported" | "creator_program" | "partial" | "unavailable";

export type RevenueSource = "reported" | "estimated" | "none";

/** A metric the platform genuinely does not expose, with the reason shown in the UI. */
export interface MetricLimit {
  metric: string;
  reason: string;
}

/**
 * One calendar day of metrics. Additive counters (views, likes, …) are increments for that day;
 * `followers`/`subscribers` are the audience size at the end of the day when the API reports it.
 */
export interface MetricRow {
  day: string;
  views?: number;
  videoViews?: number;
  likes?: number;
  comments?: number;
  shares?: number;
  followers?: number;
  subscribers?: number;
  followersDelta?: number;
  subscribersDelta?: number;
  profileViews?: number;
  engagement?: number;
  reach?: number;
  impressions?: number;
  saves?: number;
  reactions?: number;
  watchMinutes?: number;
  avgViewDurationS?: number;
  ctr?: number;
  revenueCents?: number;
  currency?: string;
  revenueSource?: RevenueSource;
}

export interface CollectedContent {
  externalId: string;
  title: string;
  thumbnailUrl?: string | null;
  permalink?: string | null;
  kind?: string;
  publishedAt: string;
  views?: number;
  likes?: number;
  comments?: number;
  shares?: number;
  saves?: number;
  durationSeconds?: number | null;
  revenueCents?: number | null;
}

export interface Collected {
  /** True per-day series returned by the platform's own analytics endpoint. */
  daily?: MetricRow[];
  /** Lifetime cumulative totals captured now. The sync layer turns these into deltas. */
  snapshot?: MetricRow;
  content?: CollectedContent[];
  /** Human-readable note about partial access, shown next to the data. */
  notes?: string;
}

export interface AccountProfile {
  externalId: string;
  handle: string;
  displayName: string;
  avatarUrl?: string | null;
  followerCount?: number | null;
  metadata?: Record<string, unknown>;
}

export interface TokenSet {
  accessToken: string;
  refreshToken?: string | null;
  expiresAt?: Date | null;
  scopes?: string[];
}

export interface AuthorizeInput {
  state: string;
  redirectUri: string;
  codeChallenge?: string;
}

export interface ExchangeInput {
  code: string;
  redirectUri: string;
  codeVerifier?: string | null;
}

export interface CollectInput {
  accessToken: string;
  externalId: string;
  from: string;
  to: string;
  handle?: string;
}

export interface PlatformAdapter {
  id: PlatformId;
  name: string;
  glyph: string;
  color: string;
  accessTier: string;
  revenueAccess: RevenueAccess;
  revenueNote: string;
  notes: string;
  setupDocsUrl: string;
  requiredEnv: ProviderEnvKey[];
  configured: boolean;
  capabilities: string[];
  unavailable: MetricLimit[];
  scopes: string[];
  authorizeUrl(input: AuthorizeInput): string;
  exchangeCode(input: ExchangeInput): Promise<TokenSet>;
  refresh(token: TokenSet): Promise<TokenSet>;
  profile(token: TokenSet): Promise<AccountProfile>;
  collect(input: CollectInput): Promise<Collected>;
}

export function platformMeta(adapter: PlatformAdapter): Record<string, unknown> {
  return {
    id: adapter.id,
    name: adapter.name,
    glyph: adapter.glyph,
    color: adapter.color,
    oauthConfigured: adapter.configured,
    capabilities: adapter.capabilities,
    unavailable: adapter.unavailable,
    revenueAccess: adapter.revenueAccess,
    revenueNote: adapter.revenueNote,
    notes: adapter.notes,
    setupDocsUrl: adapter.setupDocsUrl,
    requiredEnv: adapter.requiredEnv,
    accessTier: adapter.accessTier,
  };
}
