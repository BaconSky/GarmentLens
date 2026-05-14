#!/usr/bin/env bash
# Start the GarmentLens backend.
#
# Usage:
#   scripts/start-backend.sh              # stub mode (default)
#   scripts/start-backend.sh stub
#   scripts/start-backend.sh claude
#
# Claude mode resolves ANTHROPIC_API_KEY in this priority order:
#   1. Already exported in the current shell
#   2. From .env at the repo root (gitignored — see .env.example)
#   3. Interactive prompt (read -s — never echoed, never in shell history)
#
# Kills any existing backend before starting. PID → /tmp/garmentlens-backend.pid,
# logs → /tmp/garmentlens-backend.log. Waits for /actuator/health.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODE="${1:-stub}"
JAR="$ROOT_DIR/backend/build/libs/garmentlens-0.0.1-SNAPSHOT.jar"
LOG="/tmp/garmentlens-backend.log"
PIDFILE="/tmp/garmentlens-backend.pid"
BASE_URL="http://localhost:8080"

case "$MODE" in
    stub|claude) ;;
    *) echo "Usage: $0 [stub|claude]"; exit 1 ;;
esac

# 1. Stop any existing backend
if [[ -f "$PIDFILE" ]] && kill -0 "$(cat "$PIDFILE")" 2>/dev/null; then
    echo "Stopping existing backend (pid $(cat "$PIDFILE"))"
    kill "$(cat "$PIDFILE")" 2>/dev/null || true
    sleep 2
fi
pkill -f 'garmentlens.*\.jar' 2>/dev/null || true
sleep 1

# 2. Resolve env: shell-set key wins over .env
SHELL_KEY="${ANTHROPIC_API_KEY:-}"
if [[ -f "$ROOT_DIR/.env" ]]; then
    set -a
    # shellcheck disable=SC1091
    source "$ROOT_DIR/.env"
    set +a
    echo "Loaded $ROOT_DIR/.env"
fi
if [[ -n "$SHELL_KEY" ]]; then
    ANTHROPIC_API_KEY="$SHELL_KEY"
fi

# 3. Claude mode requires a key; prompt if still missing and persist to .env
if [[ "$MODE" == "claude" ]]; then
    if [[ -z "${ANTHROPIC_API_KEY:-}" ]]; then
        read -srp "ANTHROPIC_API_KEY: " ANTHROPIC_API_KEY
        ANTHROPIC_API_KEY="${ANTHROPIC_API_KEY//$'\r'/}"   # strip \r from paste artifacts
        echo
        export ANTHROPIC_API_KEY
        # Persist so future runs don't prompt again
        [[ ! -f "$ROOT_DIR/.env" ]] && cp "$ROOT_DIR/.env.example" "$ROOT_DIR/.env"
        printf '\nAI_CLASSIFIER=claude\nANTHROPIC_API_KEY=%s\n' "$ANTHROPIC_API_KEY" >> "$ROOT_DIR/.env"
        echo "Saved to $ROOT_DIR/.env"
    fi
    if [[ -z "${ANTHROPIC_API_KEY:-}" ]]; then
        echo "Error: ANTHROPIC_API_KEY required for claude mode"
        exit 1
    fi
fi

# 4. Build if jar missing
if [[ ! -f "$JAR" ]]; then
    echo "Backend jar missing; building..."
    (cd "$ROOT_DIR/backend" && ./gradlew bootJar -q --console=plain)
fi

# 5. Launch
echo "Starting backend in $(printf '%s' "$MODE" | tr '[:lower:]' '[:upper:]') mode"
AI_CLASSIFIER="$MODE" nohup java -jar "$JAR" > "$LOG" 2>&1 &
PID=$!
echo "$PID" > "$PIDFILE"

# 6. Clear the secret from THIS shell (the child has inherited its own copy)
unset ANTHROPIC_API_KEY 2>/dev/null || true

# 7. Wait for health
echo "Backend pid: $PID (logs: $LOG)"
for i in {1..60}; do
    if curl -sf "$BASE_URL/actuator/health" > /dev/null 2>&1; then
        echo "Backend ready (${i}s)"
        echo
        echo "  Frontend:       http://localhost:5173"
        echo "  Backend health: $BASE_URL/actuator/health"
        echo "  Logs:           tail -f $LOG"
        exit 0
    fi
    if ! kill -0 "$PID" 2>/dev/null; then
        echo "Backend died during startup. Last 30 lines of log:"
        tail -n 30 "$LOG"
        exit 1
    fi
    sleep 1
done
echo "Backend did not become healthy within 60s. Last 30 lines of log:"
tail -n 30 "$LOG"
exit 1
