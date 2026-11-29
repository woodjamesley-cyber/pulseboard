import { test } from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { decryptSecret, encryptSecret, pkcePair, sha256, safeEqual } from "../src/crypto.ts";

test("token encryption round-trips and hides the plaintext", () => {
  const secret = "ya29.a0AfH6SMB-example-access-token";
  const encrypted = encryptSecret(secret);
  assert.notEqual(encrypted, secret);
  assert.ok(!encrypted.includes(secret));
  assert.equal(decryptSecret(encrypted), secret);
});

test("encryption is randomised so equal tokens never produce equal ciphertext", () => {
  assert.notEqual(encryptSecret("same"), encryptSecret("same"));
});

test("tampered ciphertext is rejected instead of returning garbage", () => {
  const encrypted = encryptSecret("refresh-token-value");
  const parts = encrypted.split(".");
  const tampered = `${parts[0]}.${parts[1]}.${parts[2]}.${Buffer.from("evil").toString("base64url")}`;
  assert.equal(decryptSecret(tampered), null);
});

test("decryptSecret tolerates missing values", () => {
  assert.equal(decryptSecret(null), null);
  assert.equal(decryptSecret(""), null);
  assert.equal(decryptSecret("not-a-token"), null);
});

test("sha256 is stable and safeEqual compares correctly", () => {
  assert.equal(sha256("pulseboard"), sha256("pulseboard"));
  assert.notEqual(sha256("pulseboard"), sha256("Pulseboard"));
  assert.equal(safeEqual("same", "same"), true);
  assert.equal(safeEqual("same", "diff"), false);
});

test("PKCE challenge is the base64url SHA-256 of the verifier", () => {
  const { verifier, challenge } = pkcePair();
  assert.ok(verifier.length >= 43);
  const expected = createHash("sha256").update(verifier).digest("base64url");
  assert.equal(challenge, expected);
  assert.match(challenge, /^[A-Za-z0-9_-]+$/);
});
