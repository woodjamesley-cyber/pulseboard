import { test } from "node:test";
import assert from "node:assert/strict";
import { listAdapters, getAdapter, platformCatalogue } from "../src/providers/registry.ts";

const EXPECTED = [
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

test("all nine requested platforms are registered", () => {
  const ids = listAdapters().map((adapter) => adapter.id).sort();
  assert.deepEqual(ids, [...EXPECTED].sort());
});

test("every platform documents its revenue position and metric gaps", () => {
  for (const adapter of listAdapters()) {
    assert.ok(adapter.revenueNote.length > 20, `${adapter.id} needs a revenue explanation`);
    assert.ok(adapter.setupDocsUrl.startsWith("https://"), `${adapter.id} needs setup docs`);
    assert.ok(adapter.requiredEnv.length >= 2, `${adapter.id} must name its env vars`);
    assert.ok(adapter.unavailable.length >= 1, `${adapter.id} should state what it cannot provide`);
    for (const limit of adapter.unavailable) {
      assert.ok(limit.reason.length > 10, `${adapter.id}/${limit.metric} needs a reason`);
    }
    assert.ok(["reported", "creator_program", "partial", "unavailable"].includes(adapter.revenueAccess));
  }
});

test("authorize URLs are built with real provider endpoints and the state value", () => {
  process.env.GOOGLE_CLIENT_ID = "test-client";
  process.env.GOOGLE_CLIENT_SECRET = "test-secret";
  process.env.TIKTOK_CLIENT_KEY = "test-key";
  process.env.TIKTOK_CLIENT_SECRET = "test-secret";
  process.env.META_APP_ID = "test-app";
  process.env.META_APP_SECRET = "test-secret";
  process.env.TWITCH_CLIENT_ID = "test-client";
  process.env.TWITCH_CLIENT_SECRET = "test-secret";
  process.env.X_CLIENT_ID = "test-client";
  process.env.X_CLIENT_SECRET = "test-secret";
  process.env.THREADS_APP_ID = "test-app";
  process.env.THREADS_APP_SECRET = "test-secret";
  process.env.PINTEREST_CLIENT_ID = "test-client";
  process.env.PINTEREST_CLIENT_SECRET = "test-secret";
  process.env.SNAPCHAT_CLIENT_ID = "test-client";
  process.env.SNAPCHAT_CLIENT_SECRET = "test-secret";

  for (const adapter of listAdapters()) {
    const url = new URL(
      adapter.authorizeUrl({ state: "state-123", redirectUri: "https://api.example.com/cb", codeChallenge: "abc" }),
    );
    assert.ok(url.protocol === "https:", `${adapter.id} must use https`);
    assert.equal(url.searchParams.get("state"), "state-123", `${adapter.id} must pass state`);
    assert.equal(
      url.searchParams.get("redirect_uri"),
      "https://api.example.com/cb",
      `${adapter.id} must pass the redirect URI`,
    );
  }

  const xUrl = new URL(getAdapter("x").authorizeUrl({ state: "s", redirectUri: "https://x/cb", codeChallenge: "ch" }));
  assert.equal(xUrl.searchParams.get("code_challenge"), "ch");
  assert.equal(xUrl.searchParams.get("code_challenge_method"), "S256");
});

test("the catalogue hides no platform and reports configuration honestly", () => {
  const catalogue = platformCatalogue();
  assert.equal(catalogue.length, 9);
  for (const entry of catalogue) {
    assert.equal(typeof entry.oauthConfigured, "boolean");
    assert.ok(Array.isArray(entry.unavailable));
  }
});

test("unknown platforms are rejected rather than silently defaulting", () => {
  assert.throws(() => getAdapter("myspace"), /Unknown platform/);
});

test("Snapchat refuses to fabricate analytics without partner approval", async () => {
  const adapter = getAdapter("snapchat");
  await assert.rejects(
    () => adapter.collect({ accessToken: "token", externalId: "1", from: "2026-01-01", to: "2026-01-02" }),
    /Public Profile/,
  );
});
