import { ZodError } from "zod";

export class HttpError extends Error {
  status: number;
  code: string;
  extra: Record<string, unknown>;

  constructor(status: number, code: string, message: string, extra: Record<string, unknown> = {}) {
    super(message);
    this.name = "HttpError";
    this.status = status;
    this.code = code;
    this.extra = extra;
  }

  toBody(): Record<string, unknown> {
    return {
      error: this.code,
      message: this.message,
      requiredEnv: [],
      setupDocsUrl: "",
      ...this.extra,
    };
  }
}

export const badRequest = (message: string, extra?: Record<string, unknown>) =>
  new HttpError(400, "bad_request", message, extra);

export const unauthorized = (message = "Sign in to continue.") =>
  new HttpError(401, "unauthorized", message);

export const forbidden = (message = "You do not have access to this resource.") =>
  new HttpError(403, "forbidden", message);

export const notFound = (message = "Not found.") => new HttpError(404, "not_found", message);

export const conflict = (message: string) => new HttpError(409, "conflict", message);

export const tooManyRequests = (message = "Too many requests. Try again shortly.") =>
  new HttpError(429, "rate_limited", message);

/** A platform integration whose OAuth client credentials are not set on this deployment. */
export const integrationNotConfigured = (
  message: string,
  requiredEnv: string[],
  setupDocsUrl: string,
) => new HttpError(503, "integration_not_configured", message, { requiredEnv, setupDocsUrl });

/** The platform's own API refused the request (revoked token, missing scope, no approval). */
export const platformUnavailable = (
  message: string,
  extra: Record<string, unknown> = {},
) => new HttpError(502, "platform_unavailable", message, extra);

export function zodMessage(error: ZodError): string {
  const first = error.issues[0];
  if (!first) return "Invalid request.";
  const path = first.path.join(".");
  return path ? `${path}: ${first.message}` : first.message;
}

export interface DateRange {
  from: string;
  to: string;
  days: number;
  previousFrom: string;
  previousTo: string;
}

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

export function todayIso(): string {
  return new Date().toISOString().slice(0, 10);
}

export function addDays(iso: string, delta: number): string {
  const date = new Date(`${iso}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() + delta);
  return date.toISOString().slice(0, 10);
}

export function daysBetween(from: string, to: string): number {
  const start = Date.parse(`${from}T00:00:00Z`);
  const end = Date.parse(`${to}T00:00:00Z`);
  return Math.max(1, Math.round((end - start) / 86_400_000) + 1);
}

/**
 * Normalises a requested window. Missing bounds default to the last 30 days, the maximum window is
 * two years (the deepest history any of the supported APIs reliably returns) and the previous
 * period of equal length is computed for percentage comparisons.
 */
export function parseRange(fromRaw?: unknown, toRaw?: unknown): DateRange {
  const to = typeof toRaw === "string" && ISO_DATE.test(toRaw) ? toRaw : todayIso();
  let from =
    typeof fromRaw === "string" && ISO_DATE.test(fromRaw) ? fromRaw : addDays(to, -29);
  if (from > to) from = to;
  const maxFrom = addDays(to, -729);
  if (from < maxFrom) from = maxFrom;
  const days = daysBetween(from, to);
  return {
    from,
    to,
    days,
    previousFrom: addDays(from, -days),
    previousTo: addDays(from, -1),
  };
}

/** RFC 4180 CSV cell escaping. */
export function csvCell(value: unknown): string {
  if (value === null || value === undefined) return "";
  const text = String(value);
  return /[",\n\r]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}

export function toCsv(header: string[], rows: unknown[][]): string {
  return [header.map(csvCell).join(","), ...rows.map((row) => row.map(csvCell).join(","))].join(
    "\r\n",
  );
}
