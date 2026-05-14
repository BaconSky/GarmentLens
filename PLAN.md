# PLAN.md — GarmentLens

## Stack at a glance

- **Backend:** Java 17 + Spring Boot 3.x (Gradle Kotlin DSL)
- **Frontend:** React + TypeScript with Vite
- **Database:** PostgreSQL + Flyway migrations + JPA
- **Object storage:** MinIO (S3-compatible)
- **AI integration:** Multimodal API (Anthropic Claude) behind a `GarmentClassifier` interface; deterministic stub as default
- **Infrastructure:** Docker Compose for one-command startup

See `DECISIONS.md` for the reasoning behind each.

---

## MoSCoW

> The brief states that justifications matter more than categories themselves. Justifications below are short but each defends the placement; especially in Will-not, where the brief invited critical reading.

### Must (12)

| ID | Requirement | Originally | Justification |
|---|---|---|---|
| F1 | Upload image | 🔒 Must | Core input. The product does not exist without it. |
| F2 | MinIO (S3-compatible) storage | 🟡 Must | Production-realistic, unlocks presigned URLs as a next step, brief's recommended starting point. |
| F3 | Multimodal AI classifies type / damage / material / complexity | 🟡 Must | Removing this leaves a photo gallery — the entire stated value lives in this step. |
| F4 | List of garments with classification visible | 🔒 Must | The tailors' main screen. The queue *is* the product. |
| F5 | Image metadata persisted in DB | 🟡 Must | Without persistence the queue resets on every restart. |
| F6 | README that lets a colleague run the app from scratch | 🔒 Must | Onboarding signal; locked and reasonable. |
| D1 | Manual override of AI classification | ⚪ → Must | The brief's user description ("trusts AI for rough classification, overrides if wrong") already mandates this. Without override, wrong classifications poison the tailor's pickup decision. |
| D3 | Mark as "fully processed" → drops from active queue | ⚪ → Must | Without a "done" state the queue grows forever; tailors can't tell pending from done. Workflow breaks. |
| AI1 | AI returns structured JSON | 🟡 Should → **Must** | Load-bearing: F4 display, D1 override, and D2 confidence all require structured fields. "Free text" cannot be overridden per-attribute. The Should categorization understates how central this is. |
| S1 | File size + MIME validation on upload | ⚪ → Must | Cheap. An unbounded upload endpoint is the most likely security weakness per REFLECTION Q5. Hygiene, not paranoia. |
| UX2 | Progress indicator during upload + classification | ⚪ → Must | The AI call is 5–10 s. Without an indicator the app looks frozen. Cheap, large UX delta. |
| I1 | Docker Compose one-command startup | 🟡 Should → **Must** | Pairs with F6: "run from scratch" *is* `docker compose up`. Without it the README becomes multi-page setup notes. |

### Should (6)

| ID | Requirement | Originally | Justification |
|---|---|---|---|
| AI2 | Graceful AI failure | ⚪ → Should | Reframed as: *AI failure must not block intake.* Garment must still be creatable with empty classification + manual override fallback. |
| F7 | Live UI update | 🟡 Must → Should | A single uploader watching their own screen. Polling on the new row's status suffices. "Real-time" is a SaaS reflex applied to a single-user workflow; argued down from Must. |
| UX1 | Mobile-responsive UI | 🟡 Should | Intake likely on a tablet. Mobile-responsive at tablet width is in budget; thumb-driven phone UX is not. |
| S4 | Strip EXIF GPS metadata before storage | ⚪ → Should | Quick, real privacy hygiene; the alternative is leaking customer location data via downstream image use. |
| I2 | One meaningful automated test | ⚪ → Should | One integration test on the upload + classify happy path (Testcontainers + stub classifier) shows test culture without consuming budget. |
| I3 | Structured JSON logging | ⚪ → Should | ~5 min of Logback JSON encoder configuration. Cheap observability signal. |

### Nice (3)

| ID | Requirement | Originally | Justification |
|---|---|---|---|
| D2 | AI returns confidence per attribute (0–1) | ⚪ → Nice | UI nicety. Override is cheap; the employee will glance and fix regardless of confidence. |
| S3 | Login for intake employees | ⚪ → Nice | Internal MVP with physical access control to a shop tablet. A shared password / basic auth is ~30 min if time permits; a full user model is not. |
| AI3 | Async classification (queue/worker) | ⚪ → Nice | At ~1 upload / 12 minutes, sync + spinner is correct. Worth doing only as architecture signaling; otherwise premature. |

### Will-not (14, with justification — especially the questionable ones)

| ID | Requirement | Originally | Justification |
|---|---|---|---|
| F8 | Fikse logo in header + brand color `#0052FF` on primary buttons | 🔒 Must — **challenged** | The brief's own evaluation criteria state *"Pretty UI — function beats polish."* Three known internal users see this screen daily; they need correct queue data, not brand recognition. The time cost (tracking down a logo asset, theming a component library) buys nothing for intake speed or data quality — the only two things the product brief says this tool exists to improve. **Compromise:** "GarmentLens" is shown plainly in the header so the artefact is identifiable in a demo. |
| AI4 | ≥ 95% accuracy on garment type | ⚪ → Will-not | Unfalsifiable as written: no defined garment taxonomy, no ground-truth dataset, no measurement methodology. In 4 h the requirement is unmeetable on definition, not effort. Also conceptually clashes with D1's override flow — the two describe different trust models. |
| S2 | Rate limiting on upload endpoint | ⚪ → Will-not | One internal authenticated user uploading every ~12 minutes. No DoS surface. Rate limiting is a reflex applied to the wrong context. |
| UX3 | WCAG 2.1 AA accessibility | ⚪ → Will-not | ~3 known internal users. Compliance work is real engineering effort; defer until external users exist. |
| M1 | PWA + offline upload queue | ⚪ → Will-not | Shop has WiFi. Offline queueing introduces sync complexity for no real-world case. |
| M2 | Capacitor wrapping | ⚪ → Will-not | Pragmatic-sounding but solves no stated problem. The browser is sufficient. |
| M3 | Native iOS (Swift) + Android (Kotlin) apps | ⚪ → Will-not | Two native codebases for an internal tool used by one employee — overscoped by an order of magnitude. The most flagrant requirement on the list. |
| X1 | Multi-tenant (multiple shops sharing the instance) | ⚪ → Will-not | Directly contradicts the product definition: *"one shop, one purpose."* Building it now is architecture for a problem the brief explicitly disclaims. |
| X2 | Webhook API for external systems | ⚪ → Will-not | No stated consumer. Webhooks without consumers is integration-design theatre. |
| X3 | Real-time collaboration on the same garment | ⚪ → Will-not | The garment is a physical object in one place; the workflow is sequential by physics. There is no coherent simultaneous-edit scenario. |
| X4 | Blockchain-based immutable audit log | ⚪ → Will-not | Wrong tool. An append-only Postgres table with `created_at` + `changed_by` meets every plausible audit need at this scale. Blockchain adds operational cost and no value. |
| X5 | Customer self-upload via shared link before drop-off | ⚪ → Will-not | Changes the user model entirely. Brief excludes customers: *"not a system for end customers."* |
| X6 | Fixed price catalog visible in UI | ⚪ → Will-not | Contradicts AI-driven complexity assessment. Variable complexity → variable price; a fixed catalog renders the AI's complexity output meaningless. |
| X7 | Vipps / Stripe checkout | 🟡 Nice → Will-not | Brief explicitly excludes payment and end customers. Categorizing this as Nice is inconsistent with the product definition; moved down. |

---

## Time budget (~5 h total)

### Coding (~4.5 h, AI-assisted)

| Block | Time |
|---|---|
| Backend scaffolding (Spring Boot init, Gradle, base structure) | 25 m |
| Frontend scaffolding (Vite + React + TS) | 15 m |
| Docker Compose (Postgres + MinIO + backend) | 30 m |
| DB schema + Flyway migration + JPA entity | 20 m |
| Upload endpoint (multipart + S1 validation + MinIO put + DB row) | 40 m |
| `GarmentClassifier` interface + stub + Claude implementation | 30 m |
| Queue list endpoint + React list view | 30 m |
| Override UI + PATCH endpoint | 30 m |
| Mark-done + active-queue filter | 15 m |
| Progress indicator + status polling | 15 m |
| README | 20 m |
| One integration test (Testcontainers + stub) | 30 m |
| Buffer / hidden tax (CORS, env vars, MinIO URLs, …) | 30 m |

### Documentation (~1.5 h)

| Block | Time |
|---|---|
| PLAN.md (this doc) | 60 m |
| DECISIONS.md | 30 m |
| REFLECTION.md | 30 m |

**Honest expectation:** total project effort 5.5–7 h. The brief states that honest time reporting is weighted positively; I will report the actual figure in REFLECTION.md regardless of whether it exceeds budget.

---

## Risks (5)

1. **F3 (AI integration) overruns.** Multimodal API setup + structured-output prompt + JSON schema validation + fallback is the highest-variance block. *Mitigation:* stub is the default, so the rest of the app remains functional even if the real call doesn't.
2. **MinIO URL / networking from the browser.** Default `localhost:9000` URLs don't always reach correctly from inside the Docker network. First-time configuration of `MINIO_BROWSER_REDIRECT_URL` / public endpoint can cost 15–30 minutes. *Mitigation:* fall back to backend-proxied download if direct URLs prove fragile.
3. **Docker Compose startup ordering.** Bucket bootstrap, Postgres readiness, Flyway migration timing — small things that compound. *Mitigation:* `depends_on` with healthchecks; idempotent bucket-create on app startup.
4. **AI assistance underperforms on Spring Boot.** Many AI-generated Spring snippets mix `javax.*` (Spring Boot 2) with `jakarta.*` (Spring Boot 3) or assume outdated patterns. *Mitigation:* version-pin everything in `build.gradle.kts`, read every generated dependency before commit, hand-write the F3 integration.
5. **Override UX takes longer than budgeted.** Inline edit vs. modal, dirty state, optimistic update vs. refetch — small decisions accumulate. *Mitigation:* ship the simplest form (modal with re-fetch); document the better design in DECISIONS rather than building it.

---

## Assumptions (6)

1. **One shop, one intake employee, two tailors, one manager.** Multi-tenant out per brief.
2. **Intake device is a tablet or laptop in the shop**, not a thumb-driven phone. Mobile-responsive at tablet width is enough.
3. **AI accuracy is "good enough" with override compensating.** Not measuring or optimizing accuracy; not chasing AI4.
4. **Shop has reliable WiFi.** No offline queue needed; M1 out.
5. **Authentication is out of scope for the MVP.** Physical access control to the shop tablet is the assumed control.
6. **Anthropic Claude API for the real classifier path**, using my own API key. Cost is negligible at MVP scale.

---

## Questions for the product owner

I will email the first three as unblocking. The remaining items are observations that don't need an answer to proceed but I'd raise in the interview.

### Unblocking (would email at the start)

1. **Strategic context.** At one shop processing ~200 garments/week, the stated benefits (30–60 s saved per garment, error reduction, long-term textile data) produce a business case in the low single-digit thousands of EUR per year — well below realistic build cost. Either I'm missing strategic context (multi-shop expansion, data asset, platform play) or the project's real justification lives outside the stated benefits. **Which framing should drive priority calls when intake-side speed and tailor-side queue UX conflict?**
2. **Mail intake workflow.** The brief mentions intake "physically or via mail." For mail, does an employee photograph the garment on receipt, or is the customer expected to send a photo? This is the difference between one user model and two.
   - **Answer received:** Employee photographs the garment on receipt. Mail intake = same workflow as physical drop-off. Confirms X5 (customer self-upload) stays in Will-not; no second user model needed.
3. **Authentication scope.** For S3 (login required), should I assume shared device with no login, simple shared password, individual users, or SSO? Affects scope significantly.
   - **Answer received:** *"Prioritizing which requirements should be implemented is an important part of the task. Some requirements are outside the scope of what the MVP use case actually requires."* Read as: this is one of the requirements I'm expected to scope myself. Position stands — S3 categorised as Nice, no auth in the MVP, documented as a deliberate choice in `DECISIONS.md` §8.

### For the interview

4. **Override vs. AI4 (≥ 95% accuracy).** D1 implies AI is decision-support; AI4 implies AI is ground truth. The two describe different products. Which trust model is the design target?
5. **Fikse's existing platform.** What is it, and what's the intended relationship between GarmentLens and it — shared data model, separate, irrelevant for this MVP? Affects whether the schema should align with anything specific.

### Observations the brief invited

- The 50,000 images/month load anchor in REFLECTION Q6 is approximately 58× the realistic volume of ~866/month. I will answer the question as a thought experiment but flag the mismatch with the stated business size.
- F8 (branding) is locked-Must but the brief explicitly invites challenging locks; the MoSCoW above reflects that challenge.
- Several requirements (X1, X3, X5, X6, X7) directly contradict the product definition in the same document. I treat the product definition as authoritative and these as Will-not.
