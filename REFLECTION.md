# REFLECTION.md — GarmentLens

## 1. Plan vs reality

The full Must list shipped: upload → MinIO storage → stub classification → list view →
override → mark-done, plus the integration test (Testcontainers) and the smoke script.
What shifted:

- **AI1 (structured JSON)** moved from Should to Must during planning — load-bearing for
  per-attribute override. Confirmed correct in implementation.
- **F7 (real-time UI)** stayed at Should and was implemented as imperative state updates
  on mutations, no polling — at one user, this is indistinguishable from "real-time."
- **Real Claude API call path** was added after the initial MVP was working. Uses
  Anthropic's tool-use feature (forcing the model into a `record_garment_classification`
  tool with a strict input schema) rather than parsing JSON from prose — much more
  reliable. The stub remains the default; `AI_CLASSIFIER=claude` switches at runtime.
- **I3 (structured JSON logging)** was added as a profile switch — plain text in
  dev, JSON via `LogstashEncoder` in the `prod` profile. ~15 min, useful signal.
- **One extra test** appeared during implementation: the integration test asserts that
  a PDF upload is rejected with `400`. Wasn't in the plan; was cheap to add given the
  pattern was already in place.

## 2. What surprised me

- **Spring Boot 4's split starters strip Jackson modules.** `spring-boot-starter-webmvc`
  doesn't bring `jackson-datatype-jsr310` (needed for `OffsetDateTime`), and
  `ObjectMapper` is not auto-registered as a bean. Caught it during the first
  integration-test run; ~10 minutes to diagnose and add the explicit dependency.
- **`org.testcontainers:minio`** is not managed by Spring Boot 4's dependency BOM
  (no `@ServiceConnection` support for MinIO yet). Pinned the version explicitly.
- **MockMvc was a better fit than `TestRestTemplate`**, which Spring Boot 4 has moved
  out of the webmvc test starter. The end-to-end HTTP path is now exercised by
  `scripts/smoke.sh` instead, which is arguably a better separation anyway —
  controller-level integration vs. real-server smoke.

## 3. What I'd do differently with the same knowledge

- **Pick Spring Boot 3.x.** Boot 4 was the Initializr default and I chose to ride it.
  Three small papercuts (split starters, missing Jackson modules, deprecated
  `MaxUploadSizeExceededException` constructor) cost ~30 minutes total. On a 4h budget
  that's real.
- **Add the real Anthropic call path during the first build cycle**, not as a separate
  pass. It only took ~30 minutes (most of which was the tool-use schema design), but
  splitting it out into a follow-on iteration meant DECISIONS.md and REFLECTION.md
  needed updates after the fact. Cleaner to build it once.
- **In a real project: push for a product-owner discussion before writing a line of
  plan.** The brief contained several structural issues — a locked requirement that
  contradicts the stated evaluation criteria (F8), an unfalsifiable success metric
  (AI4 ≥ 95%), and multiple requirements that directly contradict the product
  definition (X1, X3, X5, X6). In a real engagement I would resolve these with the
  PO before committing to scope, not flag them in a document and proceed. The hiring
  context specifically expected a deliverable over a conversation, so I did both —
  documented the issues in PLAN.md and built against the corrected scope.

## 4. Requirements I'd move on second thought

- **I2 (one test) → in retrospect, comfortably Must.** I placed it as Should; in practice
  the integration test was the single most useful artifact I built. It caught the
  Spring Boot 4 / Jackson issue, the MinIO networking question, and the multipart
  binding wiring. Without it I'd have shipped broken code.
- **S4 (EXIF strip) → Will-not for v1, not Should.** I categorized it as Should but
  didn't implement it. With the stated scope (internal shop, no customer photos
  leaving the building), it would have been the right call to drop explicitly rather
  than leave it as an aspirational Should.

## 5. Biggest security weakness

The upload endpoint is **publicly reachable on the local network and unauthenticated**.
On top of that, MIME validation trusts the client-supplied `Content-Type` header
rather than sniffing magic bytes — an attacker can send arbitrary bytes labelled
`image/jpeg` and the backend stores them.

Concrete attacks at the current state:
- Resource exhaustion: hammer the endpoint, fill the MinIO bucket / Postgres rows /
  Anthropic API quota when the real path is wired in.
- Malicious file storage: upload PHP / EXE / HTML labelled as `image/jpeg`. Risk is low
  because we never execute or render the bytes, but it's still data we don't want.
- AI API budget burn: when the real classifier is enabled, each upload becomes a paid
  API call. No auth means no cost containment.

**What I'd ship before exposing this to anything but a shop LAN:** simple shared-token
auth on `/api/*`, magic-byte sniffing on uploads (e.g. Apache Tika), per-IP rate limit
on `POST /api/garments` (yes, S2 — at internet exposure scale it stops being a reflex
and starts being load-bearing).

**Hardening already applied in a self-review pass:** `X-Content-Type-Options: nosniff`
on image responses (closes the stored-XSS path even if a client manages to upload
HTML-shaped bytes labelled as `image/jpeg`), truncated upstream API error logging
(protects the log aggregator from accidentally absorbing large/sensitive response
bodies), and dropped a dead CORS origin. The three items in the previous paragraph
remain the deliberate next step.

## 6. Where it breaks under 50,000 images/month

First, the framing: 50,000/month is **~58× the stated business volume of ~200/week
(866/month)**. Designing for 50K/month would be premature for a real one-shop MVP.
That said, the question is useful as a thought experiment — bottlenecks in order:

1. **Sync classification.** Each upload holds an HTTP connection open for 5–10 s
   (real AI call). At 50K/month sustained, that's ~1 concurrent request on average
   but bursty peaks would block. **Fix:** AI3 (async queue/worker) — already documented
   as the right next step in `DECISIONS.md` §5.
2. **AI provider cost & rate limits.** 50K/month × Claude multimodal at current pricing
   is real money. Anthropic's per-account rate limit becomes the bottleneck before
   anything else. **Fix:** batch where possible, fall back to cheaper local model
   (Moondream / LLaVA) for low-confidence cases.
3. **MinIO single node.** 50K images at ~500 KB average = 25 GB/month, fine on local
   disk for many months. But no replication: a disk failure loses everything.
   **Fix:** swap MinIO for AWS S3 (one-line config — the S3-API abstraction earns its
   keep here).
4. **`GET /api/garments` returns everything.** No pagination. At 50K/month sustained,
   the active queue rarely grows past a few hundred (since tailors clear it), but if
   throughput ever lagged behind intake, the response would balloon. **Fix:** cursor
   pagination on `created_at`.
5. **No structured logging / metrics**. At this scale you need observability to know
   *which* layer is the bottleneck. I3 (structured logging) was Should and didn't
   ship — that's the first observability gap.

The current architecture survives ~5–10× the stated volume comfortably. Beyond that,
items 1 and 2 hit first.

## 7. AI tool usage

Already documented in `DECISIONS.md` §9. Headline: Claude Code drafted boilerplate
(Docker Compose, scaffolding, CRUD endpoints, README, drafts of these planning
documents). Hand-written: the `GarmentClassifier` interface boundary, the upload
validation logic, every architectural decision, every justification in PLAN.md, every
choice in DECISIONS.md, and this reflection. AI cut total time roughly in half on
mechanical work and zero on the thinking.

## 8. Honest time spent

| Phase | Hours |
|-------|-------|
| Brief review and critique (reading, identifying flaws, forming questions) | ~1 h |
| Planning (PLAN.md, DECISIONS.md, MoSCoW, questions to recruiter) | ~1 h |
| Implementation, testing, review (backend, frontend, scripts, all AI-assisted) | ~4 h |
| **Total** | **~6 h** |

The brief budgets ~30–60 min plan + ~4 h coding + reflection. I spent roughly double
on the non-code portions — the extra hour went on reading the brief carefully enough
to recognise its structural issues (contradictory requirements, unfalsifiable metrics,
locked items that conflict with the stated evaluation criteria) and articulating those
in PLAN.md and DECISIONS.md. I consider that time well spent: scope critique is half
the stated evaluation.

All implementation steps were AI-assisted using Claude Code. The ~4 h coding budget
held because AI handled the mechanical work (boilerplate, scaffolding, CRUD wiring);
the time went on the decisions that AI cannot make — the interface boundary, the
prompt and tool-use schema, the MoSCoW justifications, and this reflection.
