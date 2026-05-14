#!/usr/bin/env bash
# Stop the GarmentLens backend.
#
# Usage:
#   scripts/stop-backend.sh

set -euo pipefail

PIDFILE="/tmp/garmentlens-backend.pid"

if [[ -f "$PIDFILE" ]] && kill -0 "$(cat "$PIDFILE")" 2>/dev/null; then
    PID=$(cat "$PIDFILE")
    kill "$PID"
    echo "Sent SIGTERM to backend pid $PID"
    for i in {1..10}; do
        if ! kill -0 "$PID" 2>/dev/null; then
            echo "Stopped (${i}s)"
            rm -f "$PIDFILE"
            exit 0
        fi
        sleep 1
    done
    echo "Process didn't exit within 10s; sending SIGKILL"
    kill -9 "$PID" 2>/dev/null || true
    rm -f "$PIDFILE"
else
    # PID file stale or missing — try pattern match
    if pkill -f 'garmentlens.*\.jar' 2>/dev/null; then
        echo "Stopped (matched by pattern)"
    else
        echo "No backend running"
    fi
fi
