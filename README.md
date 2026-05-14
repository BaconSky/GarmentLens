# GarmentLens

An internal intake tool for a garment-repair shop. The intake employee photographs
a garment, an AI classifies it (type / damage / material / complexity), and tailors
work the queue from a shared list.

See **`PLAN.md`** for scope decisions and **`DECISIONS.md`** for architectural choices.

---

## Stack

- **Backend:** Java 17 · Spring Boot 4 · Gradle (Kotlin DSL) · PostgreSQL · Flyway · JPA
- **Storage:** MinIO (S3-compatible) — same client works against AWS S3 in production
- **AI:** Pluggable `GarmentClassifier` interface — deterministic stub by default; `ClaudeGarmentClassifier` calls Anthropic's multimodal Messages API via tool-use for structured output (activate with `AI_CLASSIFIER=claude` + `ANTHROPIC_API_KEY`). See `DECISIONS.md` §4.
- **Frontend:** React + TypeScript · Vite 5
- **Infrastructure:** Docker Compose (Postgres + MinIO)

## Prerequisites

- **Java 17+** (the Gradle wrapper handles Gradle itself)
- **Node 18+** with **npm 9+**
- **Docker** with `compose` v2
- `jq` and `curl` (only for the smoke-test script)

## Quick start

```bash
# 1. Bring up Postgres + MinIO (also creates the "garments" bucket)
docker compose up -d

# 2. Start the backend in stub mode — no API key needed
scripts/start-backend.sh

# 3. Frontend (in another terminal)
cd frontend && npm install && npm run dev
```

Open <http://localhost:5173>. The Vite dev server proxies `/api/*` and `/actuator/*`
to the backend at `:8080`, so the frontend uses relative URLs and CORS is not a concern.

| | URL |
|---|---|
| App | <http://localhost:5173> |
| Backend health | <http://localhost:8080/actuator/health> |
| MinIO console | <http://localhost:9001> · login `minioadmin` / `minioadmin` |

To stop the backend later: `scripts/stop-backend.sh`.

## Running with the real Claude classifier

The stub classifier is the default — deterministic, no API call, no API key. To run
the real Anthropic multimodal call path instead:

1. **Get an API key.** Sign in at <https://console.anthropic.com> and create a key.
   This is *separate billing* from any Claude.ai subscription (Pro/Max).
2. **Start the backend in claude mode:**

    ```bash
    scripts/start-backend.sh claude
    ```

   If no key is found the script prompts for it securely (`read -s` — never echoed,
   never in shell history) and saves it to `.env` at the repo root so future runs
   don't prompt again.

   Alternatively, pre-configure `.env` yourself before the first run:

    ```bash
    cp .env.example .env
    $EDITOR .env       # uncomment AI_CLASSIFIER=claude and ANTHROPIC_API_KEY=...
    ```

`start-backend.sh` resolves `ANTHROPIC_API_KEY` from (in priority order):

1. Already-exported env var in the current shell
2. `.env` at the repo root (gitignored — see `.env.example` for all options)
3. Interactive prompt — saves the entered key to `.env` for subsequent runs

Cost: with the default `claude-haiku-4-5-20251001`, a single classification costs
≈ $0.001–0.003. A $5 top-up covers thousands of demos. For higher accuracy at
~5x the cost per call, set `ANTHROPIC_MODEL=claude-sonnet-4-6` in `.env`.

> **Never** paste the key on the command line directly — it lands in your shell
> history and (if you share the terminal) in any transcript. Use `.env` or the
> interactive prompt.

## End-to-end smoke test

The smoke script brings up infra, builds and starts the backend, then exercises every
endpoint with `curl`. Use this as the "does it run?" gate.

```bash
./scripts/smoke.sh
```

By default it leaves the docker compose stack running so you can poke around
afterwards. Set `TEARDOWN=1 ./scripts/smoke.sh` to also tear down compose.

The script asserts:

1. Upload returns `201` with classification fields populated
2. List endpoint contains the new garment
3. `PATCH` override updates per-field values
4. Image endpoint streams bytes back with the right content-type
5. `POST /done` flips the workflow status and removes from the active list
6. PDF upload is rejected with `400`

## Tests

```bash
cd backend
./gradlew test
```

- **Unit tests** (no I/O): `UploadValidatorTest`, `StubGarmentClassifierTest`, `ClaudeGarmentClassifierTest`
- **Integration test** (`@SpringBootTest` + Testcontainers — real Postgres + MinIO):
  `GarmentIntakeIntegrationTest` — covers the full lifecycle through MockMvc
- **Context-load test**: `GarmentlensApplicationTests`

The integration test pulls `postgres:16-alpine` and `minio/minio:latest` Docker images
on first run.

See **`TEST_COVERAGE.md`** for the traceability matrix mapping every requirement
in `PLAN.md` to the test(s) that prove it.

## API surface

| Method | Path | Purpose |
|--------|------|---------|
| `POST` | `/api/garments` | Multipart upload — `image` field. Returns `201` with classification. |
| `GET`  | `/api/garments` | Active queue (workflow status `OPEN`), most recent first. |
| `GET`  | `/api/garments/{id}` | Single garment. |
| `PATCH`| `/api/garments/{id}` | Partial override of `type` / `damage` / `material` / `complexity`. |
| `POST` | `/api/garments/{id}/done` | Mark as fully processed → removed from active list. |
| `GET`  | `/api/garments/{id}/image` | Streams the stored image. |

Errors return JSON of the form `{"code": "...", "message": "..."}`.

## Configuration

All defaults work for local development against the bundled `docker-compose.yml`.

> ⚠️ **The default credentials shipped in `application.yml` and `docker-compose.yml`
> (`garmentlens` / `garmentlens` for Postgres, `minioadmin` / `minioadmin` for MinIO)
> are for local development only.** Override every credential via environment variables
> before exposing this to any network beyond a developer laptop.

Override via environment variables:

| Variable | Default | Purpose |
|----------|---------|---------|
| `DB_URL` | `jdbc:postgresql://localhost:5432/garmentlens` | Postgres JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `garmentlens` / `garmentlens` | Postgres credentials |
| `MINIO_ENDPOINT` | `http://localhost:9000` | MinIO S3 endpoint |
| `MINIO_ACCESS_KEY` / `MINIO_SECRET_KEY` | `minioadmin` / `minioadmin` | MinIO credentials |
| `MINIO_BUCKET` | `garments` | Bucket name |
| `UPLOAD_MAX_BYTES` | `10485760` (10 MB) | Per-file upload cap |
| `AI_CLASSIFIER` | `stub` | `stub` or `claude` |
| `ANTHROPIC_API_KEY` | _(empty)_ | Required only if `AI_CLASSIFIER=claude` |
| `ANTHROPIC_MODEL` | `claude-haiku-4-5-20251001` | Multimodal Claude model |

## Project layout

```
.
├── PLAN.md                       # MoSCoW + time budget + risks + questions
├── DECISIONS.md                  # architectural choices
├── TEST_COVERAGE.md              # requirement → test traceability matrix
├── docker-compose.yml            # Postgres + MinIO + bucket bootstrap
├── .env.example                  # template for local secrets; copy to .env (gitignored)
├── scripts/
│   ├── start-backend.sh          # one-command backend start (stub | claude)
│   ├── stop-backend.sh           # clean shutdown
│   └── smoke.sh                  # end-to-end smoke test
├── backend/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/java/co/fikse/garmentlens/
│       │   ├── api/              # controllers, DTOs, exception handler
│       │   ├── classifier/       # GarmentClassifier + StubGarmentClassifier
│       │   ├── config/           # MinIO + Upload + Classifier properties
│       │   ├── domain/           # Garment entity, repository, enums
│       │   ├── service/          # GarmentService (orchestration)
│       │   ├── storage/          # MinioStorageService
│       │   └── upload/           # UploadValidator + exception
│       ├── main/resources/
│       │   ├── application.yml
│       │   └── db/migration/V1__init.sql
│       └── test/java/co/fikse/garmentlens/
│           ├── TestcontainersConfiguration.java
│           ├── GarmentIntakeIntegrationTest.java
│           ├── classifier/StubGarmentClassifierTest.java
│           └── upload/UploadValidatorTest.java
└── frontend/
    └── src/
        ├── App.tsx
        ├── components/
        │   ├── UploadForm.tsx
        │   ├── GarmentList.tsx
        │   └── GarmentCard.tsx
        └── lib/api.ts            # fetch wrapper + types
```

## What's intentionally not here

A non-exhaustive list — full reasoning in `PLAN.md` (Will-not section):

- **No authentication.** Internal MVP, physical access controls the shop tablet. Confirmed with the product owner that scoping this is part of the task. See `DECISIONS.md` §8.
- **No async classification queue.** At ~200 garments/week, sync + a spinner is correct. Documented as the right next step at ~10× volume.
- **No multi-tenant model, no webhooks, no blockchain audit, no customer-facing flow, no checkout.** All explicitly out per the brief's product definition or the project scope.
- **No Fikse branding (challenged Locked Must).** Doesn't move the needle on intake speed for an internal MVP. See `PLAN.md` F8.

## Reflection

See `REFLECTION.md` — plan vs reality, security weakness, scaling cliff, AI tool usage, honest time tally.
