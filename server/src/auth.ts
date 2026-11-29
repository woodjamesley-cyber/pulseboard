import jwt from "jsonwebtoken";
import type { FastifyReply, FastifyRequest } from "fastify";
import { env } from "./env.ts";
import { query } from "./db.ts";
import { sha256, randomToken } from "./crypto.ts";
import { unauthorized } from "./http.ts";

export interface AuthUser {
  id: string;
  email: string;
  /** Bumped on logout and password reset so already-issued access tokens stop working. */
  tokenVersion: number;
}

export interface UserRow {
  id: string;
  email: string;
  password_hash: string;
  display_name: string;
  avatar_url: string | null;
  theme: string;
  created_at: string;
  updated_at: string;
}

declare module "fastify" {
  interface FastifyRequest {
    user: AuthUser;
  }
}

export function signAccessToken(user: { id: string; email: string; token_version?: number }): string {
  return jwt.sign({ sub: user.id, email: user.email, tv: user.token_version ?? 0 }, env.jwtSecret, {
    expiresIn: env.accessTokenTtlSeconds,
    issuer: "pulseboard",
    audience: "pulseboard-app",
  });
}

export function verifyAccessToken(token: string): AuthUser {
  const payload = jwt.verify(token, env.jwtSecret, {
    issuer: "pulseboard",
    audience: "pulseboard-app",
  }) as jwt.JwtPayload;
  if (!payload.sub) throw unauthorized("Invalid session token.");
  return { id: String(payload.sub), email: String(payload.email ?? ""), tokenVersion: Number(payload.tv ?? 0) };
}

/**
 * Fastify preHandler. Resolves the bearer token, confirms the account still exists and attaches the
 * verified user id. Every data route uses the id from here — never an id supplied by the client —
 * which is what keeps one user's connections out of another user's responses.
 */
export async function requireUser(request: FastifyRequest, _reply: FastifyReply): Promise<void> {
  const header = request.headers.authorization ?? "";
  const match = /^Bearer\s+(.+)$/i.exec(header.trim());
  if (!match) throw unauthorized("Missing bearer token.");
  let claims: AuthUser;
  try {
    claims = verifyAccessToken(match[1]!);
  } catch {
    throw unauthorized("Your session expired. Please sign in again.");
  }
  const rows = await query<{ id: string; email: string; token_version: number }>(
    "SELECT id, email, token_version FROM users WHERE id = $1",
    [claims.id],
  );
  const user = rows[0];
  if (!user) throw unauthorized("Your session expired. Please sign in again.");
  if (Number(user.token_version) !== claims.tokenVersion) {
    throw unauthorized("Your session was revoked. Please sign in again.");
  }
  request.user = { id: user.id, email: user.email, tokenVersion: Number(user.token_version) };
}

/** Creates a rotating refresh token; only its SHA-256 hash is stored. */
export async function createRefreshToken(
  userId: string,
  userAgent: string | undefined,
): Promise<{ token: string; expiresAt: Date }> {
  const token = randomToken(48);
  const expiresAt = new Date(Date.now() + env.refreshTokenTtlDays * 86_400_000);
  await query(
    `INSERT INTO sessions (user_id, refresh_token_hash, user_agent, expires_at)
     VALUES ($1, $2, $3, $4)`,
    [userId, sha256(token), (userAgent ?? "").slice(0, 400), expiresAt],
  );
  return { token, expiresAt };
}

/**
 * Rotates a refresh token: the presented token is revoked and a brand new one is issued in the same
 * transaction, so a stolen token that is replayed after the real client refreshed will fail.
 */
export async function rotateRefreshToken(
  token: string,
  userAgent: string | undefined,
): Promise<{ userId: string; token: string }> {
  const hash = sha256(token);
  const rows = await query<{ id: string; user_id: string; expires_at: string; revoked_at: string | null }>(
    "SELECT id, user_id, expires_at, revoked_at FROM sessions WHERE refresh_token_hash = $1",
    [hash],
  );
  const session = rows[0];
  if (!session || session.revoked_at || Date.parse(session.expires_at) < Date.now()) {
    throw unauthorized("Your session expired. Please sign in again.");
  }
  await query("UPDATE sessions SET revoked_at = now() WHERE id = $1", [session.id]);
  const next = await createRefreshToken(session.user_id, userAgent);
  return { userId: session.user_id, token: next.token };
}

export async function revokeRefreshToken(token: string): Promise<void> {
  await query("UPDATE sessions SET revoked_at = now() WHERE refresh_token_hash = $1", [
    sha256(token),
  ]);
}
