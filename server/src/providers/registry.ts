import { youtubeAdapter } from "./youtube.ts";
import { tiktokAdapter } from "./tiktok.ts";
import { instagramAdapter } from "./instagram.ts";
import { facebookAdapter } from "./facebook.ts";
import { twitchAdapter } from "./twitch.ts";
import { xAdapter } from "./x.ts";
import { snapchatAdapter } from "./snapchat.ts";
import { pinterestAdapter } from "./pinterest.ts";
import { threadsAdapter } from "./threads.ts";
import { isPlatformId, platformMeta } from "./types.ts";
import type { PlatformAdapter, PlatformId } from "./types.ts";
import { notFound } from "../http.ts";

const ADAPTERS: PlatformAdapter[] = [
  tiktokAdapter,
  youtubeAdapter,
  instagramAdapter,
  facebookAdapter,
  twitchAdapter,
  xAdapter,
  snapchatAdapter,
  pinterestAdapter,
  threadsAdapter,
];

const BY_ID = new Map<PlatformId, PlatformAdapter>(ADAPTERS.map((adapter) => [adapter.id, adapter]));

export function listAdapters(): PlatformAdapter[] {
  return ADAPTERS;
}

export function getAdapter(platform: string): PlatformAdapter {
  if (!isPlatformId(platform)) throw notFound(`Unknown platform '${platform}'.`);
  const adapter = BY_ID.get(platform);
  if (!adapter) throw notFound(`Unknown platform '${platform}'.`);
  return adapter;
}

export function findAdapter(platform: string): PlatformAdapter | null {
  return isPlatformId(platform) ? BY_ID.get(platform) ?? null : null;
}

export function platformCatalogue(): Record<string, unknown>[] {
  return ADAPTERS.map(platformMeta);
}
