#!/usr/bin/env bash
# Stop the entire GarmentLens stack.
#
# Usage:
#   scripts/stop.sh                # stop frontend + backend; leave docker compose running
#   scripts/stop.sh --teardown     # also `docker compose down` (containers gone, volumes survive)
#
# Volumes are NEVER deleted by this script. To wipe Postgres + MinIO data run
# `docker compose down -v` manually.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCRIPTS="$ROOT_DIR/scripts"
FRONTEND_PID="/tmp/garmentlens-frontend.pid"
TEARDOWN="${1:-}"

# ---- 1. Frontend ----

echo "==> 1. Frontend dev server"
if [[ -f "$FRONTEND_PID" ]] && kill -0 "$(cat "$FRONTEND_PID")" 2>/dev/null; then
    PID=$(cat "$FRONTEND_PID")
    pkill -P "$PID" 2>/dev/null || true
    kill "$PID" 2>/dev/null || true
    sleep 1
    pkill -f 'node.*frontend.*vite' 2>/dev/null || true
    rm -f "$FRONTEND_PID"
    echo "    Stopped"
else
    if pkill -f 'node.*frontend.*vite' 2>/dev/null; then
        echo "    Stopped (matched by pattern; PID file was stale)"
    else
        echo "    Not running"
    fi
    rm -f "$FRONTEND_PID"
fi

# ---- 2. Backend ----

echo
echo "==> 2. Backend"
"$SCRIPTS/stop-backend.sh" | sed 's/^/    /'

# ---- 3. Docker compose ----

echo
if [[ "$TEARDOWN" == "--teardown" ]]; then
    echo "==> 3. Tearing down docker compose"
    (cd "$ROOT_DIR" && docker compose down)
    echo "    Volumes retained — data still on disk for next start"
else
    echo "==> 3. Docker compose"
    echo "    Left running (fast restart next time)"
    echo "    Use 'scripts/stop.sh --teardown' to stop Postgres + MinIO too"
fi

echo
echo "==> Done"
