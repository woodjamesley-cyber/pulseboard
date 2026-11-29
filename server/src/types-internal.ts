/**
 * Internal row/typing helpers shared by the routes. Kept separate so `routes.ts` never has to
 * redeclare database shapes inline.
 */
export interface ConnectionRowLike {
  id: string;
  platform: string;
  handle: string;
  display_name: string;
  avatar_url: string | null;
  status: string;
  scopes: string[] | null;
  last_synced_at: string | null;
  created_at: string | null;
  token_expires_at: string | null;
  last_error: string | null;
  metric_days?: number;
  capabilities?: unknown;
  unavailable?: unknown;
  follower_count?: number | string | null;
}
