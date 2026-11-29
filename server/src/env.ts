import { readFileSync } from "node:fs";
import { resolve } from "node:path";

/**
 * Minimal .env loader (avoids a runtime dependency). Existing process.env values always win,
 * which is what container platforms expect.
 */
function loadDotEnv(): void {
  try {
    const raw = readFileSync(resolve(process.cwd(), ".env"), "utf8");
    for (const line of raw.split("\n")) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith("#")) continue;
      const eq = trimmed.indexOf("=");
      if (eq <= 0) continue;
      const key = trimmed.slice(0, eq).trim();
      let value = trimmed.slice(eq + 1).trim();
      if (
        (value.startsWith('"') && value.endsWith('"')) ||
        (value.startsWith("'") && value.endsWith("'"))
      ) {
        value = value.slice(1, -1);
      }
      if (process.env[key] === undefined) process.env[key] = value;
    }
  } catch {
    // No .env file: rely on real environment variables.
  }
}

loadDotEnv();

function optional(key: string): string | undefined {
  const value = process.env[key];
  return value && value.trim().length > 0 ? value.trim() : undefined;
}

/** Reads a single environment variable, treating blanks as unset. */
export function optionalEnv(key: string): string | undefined {
  return optional(key);
}

export const env = {
  nodeEnv: optional("NODE_ENV") ?? "development",
  port: Number(optional("PORT") ?? 8787),
  host: optional("HOST") ?? "0.0.0.0",
  publicBaseUrl: (optional("PUBLIC_BASE_URL") ?? "http://localhost:8787").replace(/\/$/, ""),
  databaseUrl:
    optional("DATABASE_URL") ??
    "postgres://pulseboard:pulseboard@localhost:5432/pulseboard",
  databaseSsl: optional("DATABASE_SSL") === "true",
  jwtSecret: optional("JWT_SECRET") ?? "development-only-insecure-secret-change-me",
  accessTokenTtlSeconds: Number(optional("ACCESS_TOKEN_TTL_SECONDS") ?? 900),
  refreshTokenTtlDays: Number(optional("REFRESH_TOKEN_TTL_DAYS") ?? 30),
  tokenEncryptionKey: optional("TOKEN_ENCRYPTION_KEY") ?? "",
  devReturnResetCode:
    (optional("DEV_RETURN_RESET_CODE") ?? "true") === "true" &&
    (optional("NODE_ENV") ?? "development") !== "production",
  appRedirectUri: optional("APP_REDIRECT_URI") ?? "pulseboard://oauth/callback",
  mailFrom: optional("MAIL_FROM") ?? "no-reply@pulseboard.local",
  isProduction: (optional("NODE_ENV") ?? "development") === "production",
};

export type ProviderEnvKey =
  | "GOOGLE_CLIENT_ID"
  | "GOOGLE_CLIENT_SECRET"
  | "TIKTOK_CLIENT_KEY"
  | "TIKTOK_CLIENT_SECRET"
  | "META_APP_ID"
  | "META_APP_SECRET"
  | "TWITCH_CLIENT_ID"
  | "TWITCH_CLIENT_SECRET"
  | "X_CLIENT_ID"
  | "X_CLIENT_SECRET"
  | "PINTEREST_CLIENT_ID"
  | "PINTEREST_CLIENT_SECRET"
  | "THREADS_APP_ID"
  | "THREADS_APP_SECRET"
  | "SNAPCHAT_CLIENT_ID"
  | "SNAPCHAT_CLIENT_SECRET";

export function creds(...keys: ProviderEnvKey[]): Record<string, string> {
  const out: Record<string, string> = {};
  for (const key of keys) out[key] = optional(key) ?? "";
  return out;
}

export function hasCreds(...keys: ProviderEnvKey[]): boolean {
  return keys.every((key) => (optional(key) ?? "").length > 0);
}
