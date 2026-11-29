import EmbeddedPostgres from "embedded-postgres";
import { mkdirSync } from "node:fs";

/**
 * Starts a throwaway Postgres for local development or CI smoke tests, without Docker or root.
 * Data lives in /tmp so it never bloats the repository.
 *
 *   node scripts/local-db.ts          # foreground, logs the connection string
 *
 * Then point DATABASE_URL at postgres://pulseboard:pulseboard@localhost:55432/pulseboard
 */
const port = Number(process.env.LOCAL_DB_PORT ?? 55432);
const dataDir = process.env.LOCAL_DB_DIR ?? "/tmp/pulseboard-pg";

mkdirSync(dataDir, { recursive: true });

const pg = new EmbeddedPostgres({
  databaseDir: dataDir,
  user: "pulseboard",
  password: "pulseboard",
  port,
  persistent: true,
});

async function main(): Promise<void> {
  await pg.initialise();
  await pg.start();
  try {
    await pg.createDatabase("pulseboard");
  } catch {
    // Database already exists on subsequent runs.
  }
  console.log(`postgres ready: postgres://pulseboard:pulseboard@localhost:${port}/pulseboard`);
  const stop = async () => {
    await pg.stop().catch(() => undefined);
    process.exit(0);
  };
  process.on("SIGINT", () => void stop());
  process.on("SIGTERM", () => void stop());
  setInterval(() => undefined, 60_000);
}

main().catch((error) => {
  console.error("local-db failed:", error);
  process.exit(1);
});
