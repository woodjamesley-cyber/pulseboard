# Pulseboard

**One dashboard for every social account you own.** Pulseboard is a native Android analytics app
(Kotlin + Jetpack Compose) with its own Node/Postgres backend. It connects accounts through each
platform's official OAuth flow and shows real views, likes, followers, engagement, content
performance and — where the platform actually exposes it — revenue.

The design rule for the whole project is simple: **never invent a number.** If an API does not return
a metric, the app says *Not available* and explains why, instead of filling the gap with an estimate.

---

## What is in this repository

```
.
├── app/                          Android app (Kotlin, Jetpack Compose, Material 3)
│   └── src/main/java/com/pulseboard/analytics/
│       ├── data/                 Retrofit API client, DTOs, repository, secure session store
│       ├── ui/                   Design system, charts, and the seven screens
│       ├── notifications/        Periodic sync worker + insight notifications
│       └── util/                 Formatting, deltas, CSV/PDF export
├── server/                       Fastify + Postgres API (TypeScript, run directly by Node 24)
│   ├── src/providers/            One adapter per platform (OAuth + data collection)
│   ├── src/analytics.ts          Aggregation queries (sums, audience stock, series, insights)
│   ├── src/sync.ts               Sync engine: token refresh, snapshots, notifications
│   ├── scripts/migrate.ts        Idempotent schema migration
│   ├── scripts/local-db.ts       Throwaway Postgres for local development (no Docker needed)
│   ├── scripts/smoke.ts          56-check end-to-end test against a live API + database
│   └── start-local.sh            One command: secrets, database, schema and API
├── .github/workflows/android.yml Builds debug + release APKs on every push
└── .github/workflows/server.yml  Typecheck, unit tests and the API smoke test
```

---

## The app

Seven sections, all functional and wired to the API:

| Section | What it does |
| --- | --- |
| **Dashboard** | Combined views, likes, followers, subscribers, comments, shares and revenue with change versus the previous period, platform breakdown, sync status, date filter |
| **Platforms** | One card per platform with connection state, live totals and a link to its own analytics page |
| **Platform detail** | Per-platform totals, daily chart, "unavailable" explanations, recent content with thumbnails |
| **Analytics** | Interactive charts (views, likes, follower growth, engagement, revenue), platform comparison, creator score ring, growth projection, best posting times |
| **Revenue** | Reported vs estimated vs unavailable per platform, revenue trend, day/week/month/year/all-time totals, explicit disclosure text |
| **Top content** | Best posts/videos with thumbnail, platform, metrics and engagement rate; sortable by views, likes, comments, shares or engagement |
| **Connections** | Connect / reconnect / disconnect, permission scope display, per-account sync, "what is missing" per platform |
| **Settings** | Profile (avatar, display name), theme (dark/light/system), server URL, notification preferences, CSV/PDF export, sign out |

Navigation is a bottom bar with five destinations on phones and a persistent sidebar with all seven
on tablets (the shell switches at 760dp). Every screen is built from the same design system: a dark
palette (ink `#08090D`, violet `#7C5CFF`, mint `#2EE6A8`), rounded stat cards, tabular numerals and
Canvas-drawn charts that animate into place.

Account flows included: sign up, log in, log out, forgot password, reset password, avatar upload,
theme preference. Sessions are JWT access tokens (15 min) plus rotating refresh tokens.

---

## How data honesty is enforced

These are implementation rules, not slogans:

1. **Every number originates from a platform API.** `metrics_daily` only ever stores values returned
   by an API, or the difference between two such snapshots.
2. **Missing metrics are declared.** Each adapter ships a `unavailable` list (metric + reason). The
   API returns it and the UI renders "Not available" with the reason.
3. **Revenue is never estimated locally.** It is shown only when the platform returns it
   (`revenue_source = reported`) and is labelled as reported. Everything else is "Unavailable".
4. **Snapshot vs daily.** Platforms with a real per-day analytics endpoint (YouTube, Facebook,
   Instagram, Pinterest, Threads) write daily rows. Platforms that only expose lifetime totals
   (TikTok, Twitch, X) are snapshotted: the first sync records a **baseline** (zero increments plus
   the cumulative totals, shown as "lifetime" figures) and later syncs record observed deltas. The
   app states this on the platform page instead of pretending history exists.
5. **Sync timestamps are real.** `connections.last_synced_at` is shown on the dashboard, platforms and
   revenue screens.
6. **A failed API call is an error, not a zero.** If a platform refuses a request the connection is
   marked `ERROR`/`EXPIRED` with the platform's own message, which the app displays.

---

## Platform support

All nine adapters talk to the real provider APIs. What you can see depends on *your* app credentials
and the platform's approval process — this table is the honest state of each integration.

| Platform | OAuth | Data collected | Revenue | What you must provide |
| --- | --- | --- | --- | --- |
| **YouTube** | Google OAuth 2.0 | Channel views, likes, comments, shares, watch minutes, avg view duration, subscriber count, uploads with per-video stats, daily series | ✅ Reported (YouTube Analytics API, monetary scope) | Google Cloud project + OAuth client; channel in the YouTube Partner Programme for revenue |
| **TikTok** | Login Kit v2 | Profile stats, follower count, 20–60 recent videos with per-video views/likes/comments/shares | ❌ No public payout API | TikTok developer app with Login Kit + Display API scopes (production scopes need app review) |
| **Instagram** | Facebook Login | Followers, per-day reach/profile views/impressions (each requested separately), recent media with insights (views, reach, saves, shares) | ❌ Not exposed by Meta | Meta app with Instagram Graph API; Instagram **professional** account linked to a Facebook Page; app review for insights |
| **Facebook** | Facebook Login | Page impressions, engagements, views, follower count, recent posts with reactions/comments/shares | ⚠️ Partner-only (`facebook_page_monetization_insights`) | Meta app with `read_insights`; admin of a Facebook Page |
| **Twitch** | Twitch OAuth | Follower total, recent broadcasts with VOD view counts | ❌ Not in Helix | Twitch app (client id/secret) |
| **X (Twitter)** | OAuth 2.0 + PKCE | Profile metrics, recent posts with impressions/likes/replies/reposts | ❌ Not exposed | X developer app with OAuth 2.0; **a paid API tier is required for reads** |
| **Snapchat** | Snap OAuth | Account identity only until Snap approves Public Profile analytics | ⚠️ Partner-only | Snap developer app; Public Profile API access is granted after review |
| **Pinterest** | Pinterest OAuth | Account totals, per-day impressions/saves/clicks, recent pins with per-pin analytics | ❌ Not exposed | Pinterest app with v5 scopes (analytics needs app review) |
| **Threads** | Threads API | Followers, post list, per-post views/likes/replies/reposts, window totals | ❌ Not exposed | Meta app with the Threads API product |

Connecting a platform whose credentials are missing returns HTTP 503 naming the exact environment
variables and the setup docs link — the app surfaces both. Nothing is simulated.

**Redirect URI to register with every provider:** `https://YOUR_API_HOST/v1/oauth/callback`
(the server exchanges the code, then redirects the browser to `pulseboard://oauth/callback`).

---

## Getting started

### 1. Backend

Requirements: Node 22+ (Node 24 recommended), Postgres 14+.

The fastest path — one command, no Docker, no root:

```bash
cd server
chmod +x start-local.sh
./start-local.sh
```

It creates `.env` with generated secrets, starts a private Postgres, applies the schema, starts the
API and prints the addresses to enter in the app.

With Docker instead:

```bash
cd server
cp .env.example .env          # fill in JWT_SECRET, TOKEN_ENCRYPTION_KEY and any platform keys
npm ci
docker compose up -d db
npm run migrate
npm run dev                   # http://localhost:8787
```

Health check: `curl http://localhost:8787/health` → `{"ok":true,...}`

Generate secrets with `openssl rand -base64 48`. In production the API refuses to start with the
development JWT secret, a short `TOKEN_ENCRYPTION_KEY`, or no encryption key at all.

### 2. Android app

Requirements: JDK 17 and the Android SDK (platform 35, build-tools 35.0.0).

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties   # or set ANDROID_HOME
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
```

The debug APK's default server address is `http://10.0.2.2:8787/` (the host machine as seen from an
emulator). On a physical device, tap **Server** on the sign-in screen (or open **Settings → Server**)
and enter your API URL; the value is validated and used immediately without reinstalling. CI can bake
a different default with the repository variable `PULSEBOARD_API_BASE_URL`.

Google sign-in for OAuth opens the system browser, so the backend must be reachable over HTTPS from
the phone. For local testing, use a tunnel (Cloudflare Tunnel, ngrok) and set `PUBLIC_BASE_URL` to
that HTTPS origin, then register the matching redirect URI with each provider.

### 3. APKs

`.github/workflows/android.yml` builds both APKs on every push to `main`:

- Download from the run's **Artifacts**: `pulseboard-debug-apk`, `pulseboard-release-apk`.
- Pushing a tag (`git tag v1.0.1 && git push origin v1.0.1`) attaches both APKs to a GitHub Release.

Install with `adb install -r pulseboard-release.apk`, or copy the APK to the device and allow
"Install unknown apps" for your file manager. The release APK is signed with the debug key unless
you add `RELEASE_KEYSTORE_*` secrets, which keeps CI output installable out of the box; replace it
with your own keystore before publishing to a store.

App identity: name **Pulseboard**, package **`com.pulseboard.analytics`**, minSdk 26, targetSdk 35,
portrait/landscape and tablet layouts.

---

## Troubleshooting: the app says it cannot reach the server

The APK ships pointing at `http://10.0.2.2:8787/`. That address is **your computer as seen from the
Android emulator** — it only resolves while a Pulseboard backend is actually running on the machine
that hosts the emulator. Nothing is bundled inside the app, by design: analytics need a server to
hold the platform tokens.

1. **Start the backend** on your computer:

   ```bash
   cd server
   chmod +x start-local.sh
   ./start-local.sh
   ```

   It creates `.env` with fresh secrets, boots a private Postgres (no Docker or root needed), applies
   the schema, starts the API and prints the addresses to use. Docker users can instead run
   `docker compose up -d db && npm run migrate && npm run dev`.

2. **Check it answers:** open <http://127.0.0.1:8787/health> in a browser — you should see
   `{"ok":true,...}`. If that fails, the server is not running (or the port is taken).

3. **Pick the right address for your device:**

   | Where the app runs | Address to enter |
   | --- | --- |
   | Android emulator, backend on the same computer | `http://10.0.2.2:8787/` |
   | Phone or tablet on the same Wi-Fi | `http://<your-LAN-IP>:8787/`, printed by the starter |
   | Hosted backend | `https://your-domain.example/` |

4. **Point the app at it:** on the sign-in screen tap **Server: …**, paste the address, tap
   **Save server URL**, then retry. From 1.0.1 the error banner also shows the address it tried, so you
   can compare it with what the starter printed.

If the address is right but connections still time out, check the computer's firewall allows inbound
TCP on 8787 and that both devices are on the same network.

---

## Architecture

```
Android app (Kotlin/Compose)
  │  HTTPS + Bearer access token (15 min)
  ▼
Fastify API ──────────────► Postgres
  │  users, sessions, connections (encrypted tokens), metrics_daily,
  │  content_items, sync_runs, notifications, oauth_states
  │
  └──► platform APIs (YouTube, TikTok, Meta, Twitch, X, Snap, Pinterest, Threads)
        OAuth code exchanged server-side; refresh tokens encrypted with AES-256-GCM
```

**Security model**

- The app never holds a client secret or a platform token. It receives only a short-lived JWT.
- Platform access/refresh tokens are encrypted at rest with AES-256-GCM (`TOKEN_ENCRYPTION_KEY`).
- Refresh tokens are random, stored as SHA-256 hashes, and rotated on every use; replaying an old
  one is rejected.
- Log out and password reset bump `users.token_version`, which invalidates outstanding access tokens
  immediately.
- Every query is scoped by `user_id` taken from the verified JWT — never from a request parameter.
  The smoke test proves one account cannot read, sync or delete another account's connections.
- Passwords use bcrypt (cost 12); auth endpoints are rate limited; `forgot password` answers
  identically for unknown emails.

### API reference

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/v1/auth/register`, `/v1/auth/login` | Create an account / sign in |
| `POST` | `/v1/auth/refresh`, `/v1/auth/logout` | Rotate a session / revoke all sessions |
| `POST` | `/v1/auth/password/forgot`, `/v1/auth/password/reset` | Password reset |
| `GET/PATCH` | `/v1/me` | Profile; `POST /v1/me/avatar` for the picture |
| `GET` | `/v1/platforms` | Catalogue with capabilities, gaps, revenue position, required env |
| `GET` | `/v1/connections` | Connected accounts with status and last sync |
| `POST` | `/v1/connections/:id/sync` | Refresh one account; `DELETE` disconnects it |
| `GET` | `/v1/oauth/:platform/start` | Begin OAuth (returns the provider URL) |
| `GET` | `/v1/oauth/callback` | Provider redirect target; stores the connection and deep-links back |
| `GET` | `/v1/analytics/overview` | Totals, previous period, per-platform summaries |
| `GET` | `/v1/analytics/timeseries` | Chart series (`metric`, `granularity=day\|week\|month`, `split=platform`) |
| `GET` | `/v1/analytics/platforms/:platform` | One platform's totals, series, gaps |
| `GET` | `/v1/content/top` | Top content with `sort=views\|likes\|comments\|shares\|engagement` |
| `GET` | `/v1/revenue` | Revenue by platform, trend, period totals, disclosure |
| `GET` | `/v1/insights` | Creator score, projection, best posting times, engagement rate |
| `GET/POST` | `/v1/notifications`, `/v1/notifications/read` | Inbox and read state |
| `GET/PUT` | `/v1/notifications/settings` | Notification preferences |
| `GET` | `/v1/export/csv` | Daily metrics CSV for the selected range |

---

## Testing

Automated and reproducible:

- **17 unit tests** (`cd server && npm test`) — encryption round-trip and tamper rejection, hashing,
  PKCE, date-range maths, CSV escaping, platform registry invariants (all nine adapters present,
  every gap documented, state/redirect passed in every authorise URL, Snapchat refuses to fabricate).
- **56 end-to-end checks** (`node scripts/smoke.ts` against a running API + Postgres) — registration,
  duplicate/short-password rejection, login, refresh rotation and replay rejection, password reset
  revoking sessions, all nine platforms listed, honest 503 for unconfigured OAuth, empty-account
  behaviour, seeded-fixture aggregation (sums, latest-follower stock, revenue, window narrowing,
  timeseries, platform split, content sorting, insights), CSV export, notification settings, and
  per-user isolation including refused cross-user sync/delete.
- **`npm run typecheck`** — strict TypeScript, no errors.
- **`./gradlew :app:assembleDebug` and `:app:assembleRelease`** — both APKs build; CI verifies their
  badging and signature with `aapt2`/`apksigner`.

Not verified here, and why:

- **Live OAuth against the nine platforms.** No provider credentials exist in this environment, and
  each app needs its owner's developer account and (for several) an approval review. The adapters
  implement the documented endpoints; a sync with wrong credentials returns the provider's own error.
- **On-device UI.** No emulator/device was available, so navigation, tablet layout and chart animation
  were compiled and reviewed but not clicked through on hardware.

---

## Notification behaviour

The periodic worker (every 6 hours, plus the 15-minute server sweep) can raise: follower milestones
(crossing a configurable step), view spikes (a day above the recent average by a configurable
percentage), new reported revenue, high-engagement recent posts. Every notification is deduplicated
by a key so a milestone is announced once, respects quiet hours, and is only created from data that
was actually returned by a platform.

## Known limitations

- Snapshot-only platforms have no history until they have been synced at least twice; the first sync
  is a baseline and the UI says so.
- Instagram/Facebook/TikTok/X/Pinterest analytics scopes commonly require app review before they work
  for accounts outside the developer's own test users.
- X reads require a paid API tier; without one the connection reports the 403 from X verbatim.
- Pinterest's v5 API retired likes; the adapter reports saves and clicks instead.
- Video watch time is only available from YouTube.
- Revenue is displayed in USD because that is the currency the APIs return; per-currency conversion is
  not attempted.
