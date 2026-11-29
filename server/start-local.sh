#!/usr/bin/env bash
# Pulseboard one-command local backend.
#
#   ./start-local.sh
#
# Creates .env with generated secrets on first run, starts a private Postgres (no Docker, no root),
# applies the schema, starts the API on port 8787 and prints the address to enter in the Android app.
#
# Use Ctrl+C to stop everything.
set -euo pipefail
cd "$(dirname "$0")"

PORT="${PORT:-8787}"
PG_PORT="${LOCAL_DB_PORT:-55432}"

say() { printf '\033[1;35m%s\033[0m\n' "$*"; }
fail() { printf '\033[1;31m%s\033[0m\n' "$*" >&2; exit 1; }

# Portable TCP probe: no nc/netcat dependency on any platform.
port_open() {
  node -e 'const net=require("net");const s=net.connect(Number(process.argv[1]),"127.0.0.1");s.on("connect",()=>{s.destroy();process.exit(0)});s.on("error",()=>process.exit(1));s.setTimeout(1200,()=>{s.destroy();process.exit(1)})' "$1" >/dev/null 2>&1
}

# ---------------------------------------------------------------- requirements
command -v node >/dev/null 2>&1 || fail "Node.js is required (version 22 or newer). Install it from https://nodejs.org"
NODE_MAJOR="$(node -p 'process.versions.node.split(".")[0]')"
if [ "$NODE_MAJOR" -lt 22 ]; then
  fail "Node $(node -v) is too old. Pulseboard runs the TypeScript sources directly and needs Node 22+."
fi

if [ ! -d node_modules ]; then
  say "Installing backend dependencies (first run only)…"
  npm install --no-audit --no-fund
fi

# ---------------------------------------------------------------- .env
random_hex() { node -e 'console.log(require("node:crypto").randomBytes(32).toString("hex"))'; }

if [ ! -f .env ]; then
  say "Creating server/.env with fresh secrets…"
  cp .env.example .env
  JWT="$(random_hex)"
  ENC="$(random_hex)"
  node - "$JWT" "$ENC" <<'NODE'
const fs = require("node:fs");
const [jwt, enc] = process.argv.slice(2);
let text = fs.readFileSync(".env", "utf8");
text = text.replace(/^JWT_SECRET=.*$/m, `JWT_SECRET=${jwt}`);
text = text.replace(/^TOKEN_ENCRYPTION_KEY=.*$/m, `TOKEN_ENCRYPTION_KEY=${enc}`);
fs.writeFileSync(".env", text);
NODE
fi

# ---------------------------------------------------------------- database
DB_LINE="$(grep -E '^DATABASE_URL=' .env | tail -1 || true)"
DB_URL="${DB_LINE#DATABASE_URL=}"

if [ -z "$DB_URL" ] || [ "$DB_URL" = "postgres://pulseboard:pulseboard@localhost:5432/pulseboard" ]; then
  if port_open 5432; then
    say "Using the Postgres already listening on port 5432."
  else
    say "Starting a private Postgres on port ${PG_PORT} (no Docker needed)…"
    LOCAL_DB_PORT="$PG_PORT" node scripts/local-db.ts > /tmp/pulseboard-db.log 2>&1 &
    DB_PID=$!
    for _ in $(seq 1 45); do
      if port_open "$PG_PORT"; then break; fi
      sleep 1
    done
    port_open "$PG_PORT" || {
      tail -20 /tmp/pulseboard-db.log || true
      fail "Postgres did not start. See the log above."
    }
    DB_URL="postgres://pulseboard:pulseboard@localhost:${PG_PORT}/pulseboard"
    node - "$DB_URL" <<'NODE'
const fs = require("node:fs");
const url = process.argv[2];
let text = fs.readFileSync(".env", "utf8");
if (/^DATABASE_URL=.*$/m.test(text)) text = text.replace(/^DATABASE_URL=.*$/m, `DATABASE_URL=${url}`);
else text += `\nDATABASE_URL=${url}\n`;
fs.writeFileSync(".env", text);
NODE
    trap 'kill ${DB_PID:-0} 2>/dev/null || true; kill ${API_PID:-0} 2>/dev/null || true' EXIT INT TERM
  fi
fi

# ---------------------------------------------------------------- schema
say "Applying database schema…"
node scripts/migrate.ts

# ---------------------------------------------------------------- address
LAN_IP=""
if command -v ipconfig >/dev/null 2>&1; then
  LAN_IP="$(ipconfig getifaddr en0 2>/dev/null || true)"
fi
if [ -z "$LAN_IP" ] && command -v hostname >/dev/null 2>&1; then
  LAN_IP="$(hostname -I 2>/dev/null | awk '{print $1}')"
fi
if [ -z "$LAN_IP" ]; then
  LAN_IP="$(node -e 'const os=require("os");const i=Object.values(os.networkInterfaces()).flat().find(n=>n&&n.family==="IPv4"&&!n.internal);console.log(i?i.address:"")' 2>/dev/null || true)"
fi

cat <<BANNER

  Pulseboard API is starting on port ${PORT}.

  Enter one of these in the app under "Server" on the sign-in screen:
      Android emulator : http://10.0.2.2:${PORT}/
      This computer    : http://127.0.0.1:${PORT}/
BANNER
if [ -n "$LAN_IP" ]; then
  echo "      Phone / tablet   : http://${LAN_IP}:${PORT}/   (same Wi-Fi network)"
fi
cat <<'BANNER'

  Press Ctrl+C to stop.

BANNER

# ---------------------------------------------------------------- run
node src/index.ts &
API_PID=$!
wait "$API_PID"
