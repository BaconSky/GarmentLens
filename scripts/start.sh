#!/usr/bin/env bash
# Start the entire GarmentLens stack:
#   1. Docker compose (Postgres + MinIO)
#   2. Backend (stub mode by default, claude if requested)
#   3. Frontend dev server (Vite on :5173)
#
# Usage:
#   scripts/start.sh              # backend in stub mode (default)
#   scripts/start.sh stub
#   scripts/start.sh claude       # real Anthropic API — see README for key handling
#
# Idempotent: safe to re-run. Existing backend/frontend get restarted.
# Docker compose is left untouched if already up.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCRIPTS="$ROOT_DIR/scripts"
FRONTEND_DIR="$ROOT_DIR/frontend"
FRONTEND_LOG="/tmp/garmentlens-frontend.log"
FRONTEND_PID="/tmp/garmentlens-frontend.pid"
MODE="${1:-stub}"

case "$MODE" in
    stub|claude) ;;
    *) echo "Usage: $0 [stub|claude]"; exit 1 ;;
esac

# ---- 1. Infra ----

echo "==> 1. Docker compose: Postgres + MinIO"
(cd "$ROOT_DIR" && docker compose up -d postgres minio minio-init)

echo
echo "==> 2. Waiting for Postgres"
for i in {1..30}; do
    if docker exec garmentlens-postgres pg_isready -U garmentlens > /dev/null 2>&1; then
        echo "    Postgres ready (${i}s)"
        break
    fi
    sleep 1
done

echo
echo "==> 3. Waiting for MinIO"
for i in {1..30}; do
    if curl -sf http://localhost:9000/minio/health/live > /dev/null 2>&1; then
        echo "    MinIO ready (${i}s)"
        break
    fi
    sleep 1
done

# ---- 2. Backend ----

echo
echo "==> 4. Backend ($MODE)"
"$SCRIPTS/start-backend.sh" "$MODE"

# ---- 3. Frontend ----

echo
echo "==> 5. Frontend dev server"

# Install deps on first run
if [[ ! -d "$FRONTEND_DIR/node_modules" ]]; then
    echo "    Installing frontend dependencies..."
    (cd "$FRONTEND_DIR" && npm install --no-audit --no-fund)
fi

# Stop any existing dev server (PID file may be stale; sweep by pattern too)
if [[ -f "$FRONTEND_PID" ]] && kill -0 "$(cat "$FRONTEND_PID")" 2>/dev/null; then
    pkill -P "$(cat "$FRONTEND_PID")" 2>/dev/null || true
    kill "$(cat "$FRONTEND_PID")" 2>/dev/null || true
fi
pkill -f 'node.*frontend.*vite' 2>/dev/null || true
sleep 1

# Start fresh — needs cd because npm reads package.json relative to cwd
(cd "$FRONTEND_DIR" && nohup npm run dev > "$FRONTEND_LOG" 2>&1 & echo $! > "$FRONTEND_PID")

echo "    Frontend pid: $(cat "$FRONTEND_PID") (logs: $FRONTEND_LOG)"
for i in {1..30}; do
    if curl -sf http://localhost:5173 > /dev/null 2>&1; then
        echo "    Frontend ready (${i}s)"
        break
    fi
    sleep 1
done

# ---- 4. Done ----

echo
echo "================================================"
echo "  ALL UP — backend in $MODE mode"
echo "================================================"
echo
echo "  App           http://localhost:5173"
echo "  Backend       http://localhost:8080/actuator/health"
echo "  MinIO console http://localhost:9001  (minioadmin / minioadmin)"
echo
echo "  Backend logs  tail -f /tmp/garmentlens-backend.log"
echo "  Frontend logs tail -f $FRONTEND_LOG"
echo
echo "  Stop with     scripts/stop.sh"
