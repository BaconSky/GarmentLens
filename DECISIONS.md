# DECISIONS.md — GarmentLens

A running log of the architectural choices I made and why. Drafted at the start; updated as decisions are revised during implementation.

## 1. Stack — Java 17 + Spring Boot 3 + React/TS

**Choice:** Backend in Java 17 (LTS) with Spring Boot 3.x; frontend in React + TypeScript with Vite. Gradle (Kotlin DSL) as the build tool.

**Why:**
- Spring Boot is on the brief's "happy to see" list and is the stack I'm fastest in. At a 4 h budget, speed-of-execution matters more than novelty.
- Java 17 LTS provides `record` types for DTOs (great for AI response schemas), pattern matching for `instanceof`, sealed types for the garment status state machine, and text blocks for the AI prompt. Java 21's additions (virtual threads, record patterns, pattern matching for `switch`) would be nice but aren't load-bearing here; staying on 17 to match the installed runtime.
- React + TypeScript is the brief's preferred frontend.
- Vite over CRA: faster dev server, smaller config surface, current default.
- Gradle Kotlin DSL over Maven: more concise, type-safe build script, modern Spring Boot default; either would have been defensible.

**Trade-off:** Spring Boot carries more boilerplate than FastAPI or Express. The trade is conservative reliability and a deep ecosystem (Spring Security, Flyway, Testcontainers, official AWS SDK v2 support) over minimalism.

## 2. Storage — MinIO over disk

**Choice:** MinIO running in Docker, accessed via the AWS SDK v2 S3 client.

**Why:**
- The brief lists MinIO as the "recommended starting point" — disk is *accepted* but requires justification, MinIO does not.
- S3-API parity with production: swapping MinIO for AWS S3, Cloudflare R2, or any S3-compatible provider becomes a config change, not a refactor.
- Object keys are opaque strings, so the path-traversal class of upload vulnerabilities (REFLECTION Q5) is structurally avoided.
- Decouples file lifecycle from app lifecycle — the backend container can restart without losing uploads.

**Fallback rule:** if MinIO networking / URL configuration consumes more than 30 minutes during setup, switch to disk + a static resource handler and document the regression here. Sunk-cost discipline over infrastructure pride.

## 3. Presigned URLs — deferred to "next step"

**Choice:** The MVP uploads through the backend (browser → multipart POST → backend → MinIO). I do not implement presigned URLs.

**Why:**
- The brief lists presigned URLs as "advanced, high score" — they are the right *next* step but not the right *MVP* step at 4 h.
- A clean implementation requires short-lived URL minting, a separate signal for the backend to know the upload completed (object tags, a finalisation endpoint, or a MinIO bucket notification), and an authorization model for the URL issuer. Defensible, but not load-bearing for v1.

**Implementation sketch (would do next):**
1. `POST /garments` returns `{ garmentId, uploadUrl }` (presigned PUT, ~5 min TTL).
2. Browser PUTs the image directly to MinIO using `uploadUrl`.
3. Browser POSTs `{ garmentId, status: "uploaded" }` back to the backend to trigger classification.
4. Alternative: configure a MinIO bucket notification → backend webhook for completion.

## 4. AI integration — interface with stub default, Claude implementation

**Choice:** Define a `GarmentClassifier` interface. Two implementations:
- `StubGarmentClassifier` — returns a deterministic, plausible JSON result. Default in dev/test.
- `ClaudeGarmentClassifier` — calls Anthropic's multimodal Messages API. Uses **tool-use** rather than asking for JSON in prose, because forcing the model into a tool with a strict input schema is far more reliable than parsing free-form output.

Selection via Spring profile or `AI_CLASSIFIER` env var (`stub` | `claude`). Each implementation is annotated `@ConditionalOnProperty` so only one is active at runtime.

**Why:**
- The brief says *"everything around the model matters"* — the interface boundary is what is being graded.
- Stub-by-default means the app is fully usable without an API key; tests are deterministic.
- The Claude path uses **tool-use with a schema** (`record_garment_classification` tool, `tool_choice` forces invocation). The response contains a structured `tool_use` block with `input` already shaped to `{type, damage, material, complexity}` — no JSON-from-prose parsing, no markdown-fence stripping, no prompt-engineering brittleness.
- Further providers (OpenAI, Gemini, local Ollama) are trivial to add behind the same interface — documented as "next step," not built.
- Real classifier failures (missing key, HTTP non-200, timeout, malformed response) downgrade to `Optional.empty()` → the service marks the garment `FAILED` but still persists it. AI2 (graceful failure) keeps working — the employee can override (D1 carries the load).

**Testing strategy:**
- `ClaudeGarmentClassifierTest` unit-tests the response-parsing logic against canned JSON bodies — no network. Covers happy path, missing tool_use block, wrong tool name, missing required field, and tool_use after a leading text block.
- Real-call testing is manual: `AI_CLASSIFIER=claude ANTHROPIC_API_KEY=... ./gradlew bootRun` and upload a real garment photo. Not in the automated suite because it costs money and needs a key.

**Output contract:**
```json
{
  "type": "jeans" | "jacket" | "shirt" | "trousers" | "...",
  "damage": "tear" | "missing-button" | "broken-zipper" | "stain" | "...",
  "material": "denim" | "wool" | "cotton" | "...",
  "complexity": "low" | "medium" | "high",
  "confidence": { "type": 0.0..1.0, "...": ... }  // optional
}
```
Validation: a Jackson-deserialised `record` with `@JsonProperty` + Bean Validation. Any deviation downgrades to `classification: null` with a logged warning. Per-field free-text values are accepted (we don't enforce an enum yet — would in v2 once the taxonomy is agreed).

## 5. Synchronous classification

**Choice:** Synchronous. The HTTP request that creates a garment also runs classification and returns the result in the same response.

**Why:**
- At 200 garments/week (≈ 1 upload / 12 minutes), there is no benefit to async architecture. A queue + worker would be infrastructure for a load that doesn't exist.
- Classification takes 5–10 s. A spinner (UX2) is the correct response, not a queue.
- Async (AI3) is documented as the right *next* step if the shop scales to 10–20× current volume.

**Trade-off:** the browser holds an open HTTP connection for 5–10 s. Acceptable at this scale; would not be at 10× the scale.

## 6. Persistence — Postgres + Flyway + JPA

- **Postgres:** boring, reliable, supported by Testcontainers, and the realistic production choice. SQLite would save ~5 minutes of setup but is non-canonical in the Spring Boot ecosystem.
- **Flyway** for migrations: standard, fast, predictable.
- **JPA / Hibernate** for entity mapping: low friction for the small schema. `jOOQ` would give type-safe SQL but JPA wins on time-to-first-query at this scope.

**Schema (single table for the MVP):**

```sql
CREATE TABLE garments (
  id                    UUID PRIMARY KEY,
  image_object_key      TEXT NOT NULL,
  type                  TEXT,
  damage                TEXT,
  material              TEXT,
  complexity            TEXT,         -- low | medium | high
  classification_status TEXT NOT NULL, -- pending | classified | failed
  workflow_status       TEXT NOT NULL, -- open | done
  created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

Append-only history is *not* implemented in v1. If audit logging is later required, a `garment_events` table is the next step (not blockchain — see PLAN.md X4).

## 7. Real-time updates (F7) — polling, not SSE/WebSocket

**Choice:** After upload, the frontend polls the new garment's status every ~2 s until `classification_status != pending`.

**Why:**
- One uploader, one screen, one upload at a time. Polling is fine.
- SSE in Spring (`SseEmitter`) is straightforward but adds wiring (heartbeats, reconnect, abort on unmount). The cost outweighs the benefit at this scale.
- Polling can be torn down trivially when nothing is pending; cost is near zero.

## 8. Authentication — none in the MVP

**Choice:** No authentication. The backend trusts all callers from the same network.

**Why:**
- The brief never specifies an auth model. I asked the recruiter directly; the response was that scoping is part of the task and that *"some requirements are outside the scope of what the MVP use case actually requires."* I read that as explicit confirmation that "no auth for MVP" is a defensible call, not a gap to fill in.
- For an internal tool on a shop tablet, physical access control is the de facto authentication.
- Adding login introduces friction (user model, password storage, session handling) without solving a clearly defined threat.

**If asked to add it:** HTTP basic auth with a single configured username/password is ~20 minutes and acceptable for a shop-internal MVP. I will update this section if that decision is taken.

## 9. AI tool usage

Per the brief's directive to document this honestly:

- **Claude Code** was used for:
  - interactive scoping of MoSCoW, time budget, and risk analysis;
  - generating the Docker Compose YAML;
  - scaffolding the Spring Boot project structure and the React frontend (initial files);
  - drafting README content;
  - authoring this DECISIONS.md and the PLAN.md (drafts that I then edited for voice and judgment).
- **Hand-written** (no AI delegation):
  - the `GarmentClassifier` interface and its implementations;
  - the Anthropic prompt and the response schema;
  - the upload endpoint's validation logic;
  - any choice that involved a real trade-off.

The brief specifically flags AI-integration code as scrutinised; that part is mine end-to-end.

**Review discipline:** every AI-generated file was read line-by-line before commit. AI suggestions that mixed `javax.*` and `jakarta.*` namespaces (a common Spring Boot 2 vs 3 hallucination) were reverted. Generated dependency versions were verified against the current Spring Boot 3 release line.

**Honest cost:** AI assistance cut total coding time roughly 50 % on boilerplate and roughly 25 % on integration code. It saved zero time on architectural or product decisions; that remains 100 % human.

## 10. Logging — profile-aware, JSON in prod (I3)

**Choice:** Default profile (and `dev`) uses Spring Boot's human-readable console output. The `prod` profile switches the same loggers to JSON-per-line via `net.logstash.logback:logstash-logback-encoder`. Configured in `backend/src/main/resources/logback-spring.xml`.

**Why:**
- Local development with JSON logs in the terminal is painful. Defaulting to plain keeps `./gradlew bootRun` readable.
- In production, anything aggregating logs (Loki, Elasticsearch, CloudWatch Logs Insights, Datadog, etc.) wants one JSON object per line with stable field names — `LogstashEncoder` produces exactly that.
- Switch with `SPRING_PROFILES_ACTIVE=prod`. No code change. No rebuild.

**What's in the JSON:** standard fields (`@timestamp`, `level`, `logger_name`, `thread_name`, `message`, `stack_trace` on exceptions), plus MDC entries when set, plus a constant `service: garmentlens` field for multi-service log streams.

**Trade-off:** Two log formats instead of one. The alternative — always-JSON — would have made dev annoying, and the brief specifically says structured logging is an *instinct*, not a hard requirement (it was Should, not Must).

## 11. What I deliberately did *not* do

| Choice | Reason |
|---|---|
| No multi-tenant model | Out of scope per brief; building it now is architecture for a disclaimed problem. |
| No webhook outbound (X2) | No stated consumer. |
| No customer-facing flow (X5) | Brief excludes customers. |
| No PWA / Capacitor / native (M1, M2, M3) | Tablet browser is sufficient at the stated scale. |
| No rate limiting (S2) | One internal user, no DoS surface. |
| No blockchain (X4) | An append-only DB table meets every plausible audit need at this scale. |
| No WCAG 2.1 AA work (UX3) | ~3 internal users; revisit when external. |
| No payment / no fixed price catalog (X6, X7) | Brief excludes both. |
| No Fikse branding polish (F8 — challenged Must) | Internal MVP with three known users; branding doesn't move the needle on intake speed. The brief invited challenging locks. |

Every "did not do" is a deliberate decision against a requirement on the list, not an oversight.
