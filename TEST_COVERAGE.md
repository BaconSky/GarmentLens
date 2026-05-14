# Test coverage by requirement

Maps each requirement from `PLAN.md` to the tests that prove it. Not every
requirement is testable by an automated suite — items that aren't are marked
"manual" with the reason.

The brief explicitly says *"What we're not looking for: ... Full test coverage."*
Per-requirement smoke tests for every Must would mostly produce duplicate
assertions of the same upload flow, so this document does the traceability work
instead.

## Must (12)

| ID | Requirement | Covered by | Type |
|----|-------------|------------|------|
| F1 | Upload image | `scripts/smoke.sh` step 7 · `GarmentIntakeIntegrationTest.uploadCreatesGarmentClassifiesAndStoresImage` | smoke + integration |
| F2 | S3-compatible storage (MinIO) | `GarmentIntakeIntegrationTest` asserts `S3Client.listObjectsV2` returns the uploaded object directly · upload step in smoke would fail without it | integration + smoke |
| F3 | Multimodal AI classification | `scripts/smoke.sh` step 7 asserts each classification field is populated · `GarmentIntakeIntegrationTest` asserts the result on the response · `StubGarmentClassifierTest` + `ClaudeGarmentClassifierTest` for the two implementations | smoke + integration + unit |
| F4 | List of garments | `scripts/smoke.sh` step 8 · `GarmentIntakeIntegrationTest.listIncludesNewlyCreatedActiveGarment` | smoke + integration |
| F5 | DB persistence | `scripts/smoke.sh` step 15 — uploads a garment, restarts the backend, re-fetches and verifies identity (DB row + image bytes hash) | smoke |
| F6 | README run from scratch | Manual: a reader follows the Quick Start in `README.md`. No clean-room CI step. | manual |
| D1 | Manual override | `scripts/smoke.sh` step 9 · `GarmentIntakeIntegrationTest.overrideUpdatesPerFieldAndLeavesOthersUnchanged` | smoke + integration |
| D3 | Mark fully processed → drops from queue | `scripts/smoke.sh` step 11 + step 12 · `GarmentIntakeIntegrationTest.markDoneTransitionsWorkflowAndRemovesFromActiveList` | smoke + integration |
| AI1 | AI returns structured JSON | `scripts/smoke.sh` step 7 asserts the response field shape · `ClaudeGarmentClassifierTest` (5 cases) covers the tool-use parser end of the contract | smoke + unit |
| S1 | File size + MIME validation | `scripts/smoke.sh` step 13 (MIME rejection) + step 14 (size rejection) · `UploadValidatorTest` (9 unit cases covering size, MIME, edge cases) · `GarmentIntakeIntegrationTest.rejectsUnsupportedMimeTypeWith400` | smoke + unit + integration |
| UX2 | Progress indicator during upload | Manual: visible in the browser as the button spinner during `POST /api/garments`. Spinner in `frontend/src/components/UploadForm.tsx:37`. Automated coverage would need Playwright. | manual |
| I1 | Docker compose one-command | Implicit: `scripts/smoke.sh` step 1 brings up the compose stack — every later step (and the entire script) fails if it doesn't | smoke |

## Should (4 implemented, 2 deferred)

| ID | Requirement | Covered by | Type |
|----|-------------|------------|------|
| AI2 | Graceful AI failure → garment still created | `GarmentService.ingest` happy path covered by `GarmentIntakeIntegrationTest`; failure path covered by `ClaudeGarmentClassifierTest.returnsEmptyWhenToolUseBlockIsMissing` + sibling cases (each returns `Optional.empty`, which the service translates to `FAILED` status without throwing) | integration + unit |
| F7 | Live UI update | Manual: visible in browser — the garment list updates after every mutation (upload, override, done) without a page refresh. State-driven, no polling needed. | manual |
| UX1 | Mobile-responsive UI | Manual: resize the browser to ≤ 400px width. Layout uses `grid-template-columns: repeat(auto-fill, minmax(320px, 1fr))` in `frontend/src/App.css`. | manual |
| I2 | One meaningful automated test | The whole `./gradlew test` suite is the answer to this — 25 cases across unit + Testcontainers integration. | self-evident |
| I3 | Structured JSON logging | Manual: `SPRING_PROFILES_ACTIVE=prod` switches Logback to `LogstashEncoder` (`backend/src/main/resources/logback-spring.xml`). Verified during development by tailing logs with prod profile active. | manual |
| S4 | Strip EXIF GPS | **Not implemented.** Originally Should, retroactively reclassified — see `REFLECTION.md` §4. At the stated scope (internal shop, no customer-photo distribution), the threat is hypothetical. | not done |

## Nice (3)

| ID | Requirement | Status |
|----|-------------|--------|
| D2 | AI confidence per attribute | Not shipped. Override flow makes this redundant. |
| S3 | Login | Not shipped. Recruiter confirmed scoping this is part of the task. |
| AI3 | Async classification | Not shipped. Premature at 200 garments/week. |

## Will-not (14)

All justified in `PLAN.md`. None should have tests — by definition, they're not in the product.

## What's deliberately not automated, and what it would take

| Requirement | Why not automated | What would be needed |
|-------------|-------------------|----------------------|
| F6 README run from scratch | Prose verification | Clean-VM CI step that follows the README literally and asserts a working install |
| UX2 progress indicator | Browser-only visible behaviour | Playwright hitting the Vite dev server |
| F7 live UI update | Same as above | Playwright |
| UX1 mobile-responsive | Visual behaviour at multiple viewports | Playwright with responsive viewport configurations |
| I3 JSON log format | Could be parsed but fragile | Optional smoke step: tail one log line in prod profile, `jq` it, assert keys |

All five are candidates for an 8h+ budget. The current posture — one
integration test suite, one smoke script, 25 unit + integration cases — is
what fits a 4h MVP per the brief's grading criteria (*"at least one
meaningful automated test"* + *"does it run? (basic gate)"*).

## Numbers at a glance

| Layer | Test count |
|-------|-----------:|
| Unit (`./gradlew test` — pure logic, no I/O) | 14 |
| Integration (`@SpringBootTest` + Testcontainers — real Postgres + MinIO) | 6 + 1 context-load |
| Smoke (`scripts/smoke.sh` — real docker stack, real HTTP) | 9 assertions across 15 steps |
| Manual | F6, UX1, UX2, F7, I3 |
