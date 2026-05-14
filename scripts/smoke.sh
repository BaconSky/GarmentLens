#!/usr/bin/env bash
# GarmentLens — end-to-end smoke test
#
# Brings up Postgres + MinIO via docker compose, builds and starts the backend,
# then exercises the full API with curl. Asserts every step.
#
# Requires: docker, curl, jq, java 17+ (the backend's Gradle wrapper handles Gradle itself).
#
# By default leaves the docker compose stack running so you can poke around afterwards.
# Set TEARDOWN=1 to run `docker compose down` on exit.

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKEND_DIR="$ROOT_DIR/backend"
BASE_URL="http://localhost:8080"
TMP_IMAGE="/tmp/garmentlens-smoke-image.jpg"
BACKEND_LOG="/tmp/garmentlens-smoke-backend.log"
BACKEND_PID=""
TEARDOWN="${TEARDOWN:-0}"

# -------- helpers --------

c_red()    { printf "\033[31m%s\033[0m" "$1"; }
c_green()  { printf "\033[32m%s\033[0m" "$1"; }
c_yellow() { printf "\033[33m%s\033[0m" "$1"; }
c_bold()   { printf "\033[1m%s\033[0m" "$1"; }

step() { echo; echo "$(c_bold "==>") $(c_bold "$1")"; }
pass() { echo "    $(c_green "PASS") — $1"; }
fail() { echo "    $(c_red "FAIL") — $1"; exit 1; }
info() { echo "    $1"; }

require() {
    command -v "$1" > /dev/null || { echo "Missing required tool: $1"; exit 1; }
}

wait_for() {
    local name="$1"
    local check_cmd="$2"
    local max_seconds="${3:-60}"
    for ((i=0; i<max_seconds; i++)); do
        if eval "$check_cmd" > /dev/null 2>&1; then
            info "$name ready ($(($i + 1))s)"
            return 0
        fi
        sleep 1
    done
    fail "$name did not become ready within ${max_seconds}s"
}

restart_backend() {
    if [[ -n "$BACKEND_PID" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
        kill "$BACKEND_PID" 2>/dev/null || true
        wait "$BACKEND_PID" 2>/dev/null || true
    fi
    java -jar "$JAR" > "$BACKEND_LOG" 2>&1 &
    BACKEND_PID=$!
    info "Restarted backend (pid $BACKEND_PID)"
    wait_for "Backend" "curl -sf $BASE_URL/actuator/health" 120
}

cleanup() {
    local exit_code=$?
    echo
    if [[ -n "$BACKEND_PID" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
        info "Stopping backend (pid $BACKEND_PID)"
        kill "$BACKEND_PID" 2>/dev/null || true
        wait "$BACKEND_PID" 2>/dev/null || true
    fi
    if [[ "$TEARDOWN" == "1" ]]; then
        info "Tearing down docker compose"
        (cd "$ROOT_DIR" && docker compose down) || true
    else
        info "Leaving docker compose running (set TEARDOWN=1 to clean up)"
    fi
    rm -f "$TMP_IMAGE"
    exit "$exit_code"
}
trap cleanup EXIT INT TERM

# -------- preflight --------

require docker
require curl
require jq

step "1. Starting Postgres + MinIO via docker compose"
(cd "$ROOT_DIR" && docker compose up -d postgres minio minio-init)

step "2. Waiting for Postgres"
wait_for "Postgres" "docker exec garmentlens-postgres pg_isready -U garmentlens"

step "3. Waiting for MinIO"
wait_for "MinIO" "curl -sf http://localhost:9000/minio/health/live"

step "4. Building backend (bootJar)"
(cd "$BACKEND_DIR" && ./gradlew bootJar -q --console=plain)
JAR=$(ls "$BACKEND_DIR"/build/libs/*-SNAPSHOT.jar | head -1)
info "Built $JAR"

step "5. Starting backend"
java -jar "$JAR" > "$BACKEND_LOG" 2>&1 &
BACKEND_PID=$!
info "Backend pid: $BACKEND_PID (logs: $BACKEND_LOG)"

step "6. Waiting for backend health"
wait_for "Backend" "curl -sf $BASE_URL/actuator/health" 120

# -------- API tests --------

step "7. POST /api/garments — upload an image"
echo "fake-jpeg-smoke-test-$(date +%s)" > "$TMP_IMAGE"
UPLOAD_RESPONSE=$(curl -sf -X POST \
    -F "image=@$TMP_IMAGE;type=image/jpeg" \
    "$BASE_URL/api/garments")
echo "$UPLOAD_RESPONSE" | jq .

GARMENT_ID=$(echo "$UPLOAD_RESPONSE" | jq -r .id)
WORKFLOW_STATUS=$(echo "$UPLOAD_RESPONSE" | jq -r .workflowStatus)
CLASSIFICATION_STATUS=$(echo "$UPLOAD_RESPONSE" | jq -r .classificationStatus)
TYPE=$(echo "$UPLOAD_RESPONSE" | jq -r .type)
COMPLEXITY=$(echo "$UPLOAD_RESPONSE" | jq -r .complexity)

[[ -n "$GARMENT_ID" && "$GARMENT_ID" != "null" ]] || fail "id missing"
[[ "$WORKFLOW_STATUS" == "OPEN" ]] || fail "workflowStatus = $WORKFLOW_STATUS, expected OPEN"
[[ "$CLASSIFICATION_STATUS" == "CLASSIFIED" ]] || fail "classificationStatus = $CLASSIFICATION_STATUS, expected CLASSIFIED"
[[ -n "$TYPE" && "$TYPE" != "null" ]] || fail "type missing"
[[ "$COMPLEXITY" =~ ^(low|medium|high)$ ]] || fail "complexity = $COMPLEXITY"
pass "created $GARMENT_ID (type: $TYPE, complexity: $COMPLEXITY)"

step "8. GET /api/garments — list contains the new garment"
LIST=$(curl -sf "$BASE_URL/api/garments")
FOUND=$(echo "$LIST" | jq "map(select(.id == \"$GARMENT_ID\")) | length")
[[ "$FOUND" == "1" ]] || fail "new garment not in list (found $FOUND)"
pass "list contains the new garment"

step "9. PATCH /api/garments/{id} — override fields"
PATCH=$(curl -sf -X PATCH \
    -H "Content-Type: application/json" \
    -d '{"type":"hand-overridden","complexity":"high"}' \
    "$BASE_URL/api/garments/$GARMENT_ID")
NEW_TYPE=$(echo "$PATCH" | jq -r .type)
NEW_COMPLEXITY=$(echo "$PATCH" | jq -r .complexity)
[[ "$NEW_TYPE" == "hand-overridden" ]] || fail "type = $NEW_TYPE, expected hand-overridden"
[[ "$NEW_COMPLEXITY" == "high" ]] || fail "complexity = $NEW_COMPLEXITY, expected high"
pass "override applied"

step "10. GET /api/garments/{id}/image — image streams back"
HTTP_CODE=$(curl -sf -o /dev/null -w "%{http_code}" "$BASE_URL/api/garments/$GARMENT_ID/image")
[[ "$HTTP_CODE" == "200" ]] || fail "image fetch returned $HTTP_CODE"
pass "image endpoint returned 200"

step "11. POST /api/garments/{id}/done — mark done"
DONE=$(curl -sf -X POST "$BASE_URL/api/garments/$GARMENT_ID/done")
DONE_STATUS=$(echo "$DONE" | jq -r .workflowStatus)
[[ "$DONE_STATUS" == "DONE" ]] || fail "workflowStatus = $DONE_STATUS, expected DONE"
pass "marked done"

step "12. GET /api/garments — done garment dropped from active queue"
LIST_AFTER=$(curl -sf "$BASE_URL/api/garments")
FOUND_AFTER=$(echo "$LIST_AFTER" | jq "map(select(.id == \"$GARMENT_ID\")) | length")
[[ "$FOUND_AFTER" == "0" ]] || fail "done garment still in active list"
pass "done garment removed from active queue"

step "13. POST /api/garments with a PDF — rejected with 400 (S1 MIME check)"
TMP_PDF="/tmp/garmentlens-smoke.pdf"
echo "not-an-image" > "$TMP_PDF"
HTTP_CODE_PDF=$(curl -s -o /dev/null -w "%{http_code}" -X POST \
    -F "image=@$TMP_PDF;type=application/pdf" \
    "$BASE_URL/api/garments")
rm -f "$TMP_PDF"
[[ "$HTTP_CODE_PDF" == "400" ]] || fail "PDF upload returned $HTTP_CODE_PDF, expected 400"
pass "PDF rejected with 400"

step "14. POST oversized JPEG — rejected with 400 (S1 size check)"
# 11 MB JPEG-labelled blob — larger than UPLOAD_MAX_BYTES (10 MB), smaller
# than Spring's 15 MB multipart limit, so our UploadValidator fires (not the
# multipart parser).
TMP_BIG="/tmp/garmentlens-smoke-big.jpg"
dd if=/dev/zero of="$TMP_BIG" bs=1M count=11 status=none
HTTP_CODE_BIG=$(curl -s -o /dev/null -w "%{http_code}" -X POST \
    -F "image=@$TMP_BIG;type=image/jpeg" \
    "$BASE_URL/api/garments")
rm -f "$TMP_BIG"
[[ "$HTTP_CODE_BIG" == "400" ]] || fail "11 MB JPEG returned $HTTP_CODE_BIG, expected 400"
pass "oversized image rejected with 400"

step "15. F5 persistence — DB row + MinIO blob survive a backend restart"
PERSIST_TMP="/tmp/garmentlens-smoke-persist.jpg"
echo "persistence-test-$(date +%s%N)" > "$PERSIST_TMP"
PERSIST_RESPONSE=$(curl -sf -X POST \
    -F "image=@$PERSIST_TMP;type=image/jpeg" \
    "$BASE_URL/api/garments")
rm -f "$PERSIST_TMP"
PERSIST_ID=$(echo "$PERSIST_RESPONSE" | jq -r .id)
PERSIST_TYPE=$(echo "$PERSIST_RESPONSE" | jq -r .type)
PERSIST_DAMAGE=$(echo "$PERSIST_RESPONSE" | jq -r .damage)
PERSIST_HASH_BEFORE=$(curl -sf "$BASE_URL/api/garments/$PERSIST_ID/image" | sha256sum | awk '{print $1}')
info "Pre-restart: id=$PERSIST_ID type=$PERSIST_TYPE image-sha256=${PERSIST_HASH_BEFORE:0:16}…"

info "Restarting backend (Postgres + MinIO containers stay up)"
restart_backend

AFTER=$(curl -sf "$BASE_URL/api/garments/$PERSIST_ID")
AFTER_TYPE=$(echo "$AFTER" | jq -r .type)
AFTER_DAMAGE=$(echo "$AFTER" | jq -r .damage)
PERSIST_HASH_AFTER=$(curl -sf "$BASE_URL/api/garments/$PERSIST_ID/image" | sha256sum | awk '{print $1}')
[[ "$AFTER_TYPE" == "$PERSIST_TYPE" ]] || fail "type after restart = $AFTER_TYPE, expected $PERSIST_TYPE"
[[ "$AFTER_DAMAGE" == "$PERSIST_DAMAGE" ]] || fail "damage after restart = $AFTER_DAMAGE, expected $PERSIST_DAMAGE"
[[ "$PERSIST_HASH_AFTER" == "$PERSIST_HASH_BEFORE" ]] || fail "image bytes diverged across restart"
pass "row + image identical after restart"

echo
echo "$(c_green "==================================================")"
echo "$(c_green "  ALL SMOKE TESTS PASSED")"
echo "$(c_green "==================================================")"
