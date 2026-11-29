import { platformUnavailable } from "../http.ts";

export interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "DELETE";
  headers?: Record<string, string>;
  body?: string;
  /** Platform name used in error messages shown to the user. */
  platform: string;
  timeoutMs?: number;
}

function describe(status: number, payload: unknown): string {
  if (typeof payload === "string" && payload.trim()) return payload.slice(0, 500);
  if (payload && typeof payload === "object") {
    const object = payload as Record<string, any>;
    const message =
      object.error_description ??
      object.message ??
      object.error?.message ??
      (typeof object.error === "string" ? object.error : undefined) ??
      object.detail ??
      object.errors?.[0]?.message;
    if (typeof message === "string" && message.trim()) return message.slice(0, 500);
  }
  return `HTTP ${status}`;
}

/**
 * Performs the request and returns parsed JSON. Platform errors are surfaced verbatim (trimmed) so
 * the Android client can show the real reason — e.g. "requires an approved app" — instead of a
 * generic failure. Nothing here fabricates data: a failed call throws.
 */
export async function requestJson<T>(url: string, options: RequestOptions): Promise<T> {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), options.timeoutMs ?? 20_000);
  let response: Response;
  try {
    response = await fetch(url, {
      method: options.method ?? "GET",
      headers: {
        accept: "application/json",
        ...(options.headers ?? {}),
      },
      body: options.body,
      signal: controller.signal,
    });
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    throw platformUnavailable(`${options.platform} API unreachable: ${reason}`);
  } finally {
    clearTimeout(timeout);
  }

  const text = await response.text();
  let payload: unknown = null;
  if (text) {
    try {
      payload = JSON.parse(text);
    } catch {
      payload = text;
    }
  }

  if (!response.ok) {
    throw platformUnavailable(`${options.platform} rejected the request: ${describe(response.status, payload)}`, {
      platformStatus: response.status,
    });
  }
  return payload as T;
}

export function formBody(params: Record<string, string | number | undefined>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined) search.set(key, String(value));
  }
  return search.toString();
}

export function jsonBody(value: unknown): string {
  return JSON.stringify(value);
}

export function basicAuth(id: string, secret: string): string {
  return `Basic ${Buffer.from(`${id}:${secret}`, "utf8").toString("base64")}`;
}

export function withQuery(url: string, params: Record<string, string | number | undefined>): string {
  const parsed = new URL(url);
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== "") parsed.searchParams.set(key, String(value));
  }
  return parsed.toString();
}

export function isoDay(date: Date): string {
  return date.toISOString().slice(0, 10);
}

export function unixSeconds(iso: string): number {
  return Math.floor(Date.parse(`${iso}T00:00:00Z`) / 1000);
}
