import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { pool } from "../src/db.ts";

/**
 * Applies schema.sql then schema-extras.sql. Every statement is idempotent so this is safe to run on
 * every deploy.
 */
async function main(): Promise<void> {
  const here = dirname(fileURLToPath(import.meta.url));
  const files = ["../src/schema.sql", "../src/schema-extras.sql"];
  const client = await pool.connect();
  try {
    for (const file of files) {
      const sql = readFileSync(resolve(here, file), "utf8");
      await client.query(sql);
      console.log(`[migrate] applied ${file.replace("../src/", "")}`);
    }
    const tables = await client.query<{ table_name: string }>(
      `SELECT table_name FROM information_schema.tables
        WHERE table_schema = 'public' ORDER BY table_name`,
    );
    console.log(`[migrate] tables: ${tables.rows.map((row) => row.table_name).join(", ")}`);
  } finally {
    client.release();
    await pool.end();
  }
}

main().catch((error) => {
  console.error("[migrate] failed:", error instanceof Error ? error.message : error);
  process.exit(1);
});
