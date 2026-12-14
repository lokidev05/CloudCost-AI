# CloudCost AI — Remaining MVP Development Checklist

This checklist tracks implementation and verification. Automated tests use isolated test databases. No provider events were generated and no commit or push was made.

## Baseline

- [x] Inspected existing backend, frontend, collector, Compose, and documentation code.
- [x] Started Docker Desktop after user authorization; confirmed the Docker Engine is available.
- [x] Recorded `main` at `509321d`; it was clean before implementation and remains synchronized with `origin/main` (0 ahead, 0 behind).
- [x] Found the active PostgreSQL data volume `cloudcost-ai_cloudcost_pgdata` and separate collector queue volumes. No volume was removed or recreated.
- [x] Found no workspace `.env`; `.env` was not created or overwritten.

## Stage 1 — Infrastructure and security

- [x] Added independent Claude OTLP ingress-token verification; retained Gemini ingress-token checks.
- [x] Kept backend ingestion and analytics tokens as SHA-256 digests; documented local secret setup without adding raw credentials.
- [x] Updated Compose host bindings to loopback and added health checks.
- [x] Mapped PostgreSQL/backend to loopback ports 15432/18080 because Windows PostgreSQL and Apache processes occupy host ports 5432/8080; those processes were left untouched.
- [x] Preserved the existing PostgreSQL volume declaration and independent Claude/Gemini queue volumes.
- [x] Documented additive Flyway migrations alongside legacy Hibernate-managed schema; no destructive migration was added.
- [x] Covered missing, incorrect, and correct collector/backend authentication paths in tests.

## Stage 2 — Telemetry

- [x] Claude collector unit suite: 12 tests passed, including privacy filtering, auth, queue recovery, retry, deduplication, and acknowledgements.
- [x] Gemini collector unit suite: 14 tests passed, covering auth, allowlisting, persistence, retry, deduplication, and acknowledgements.
- [x] Backend contract tests use isolated local test data; no real provider events were sent.
- [ ] Live Claude/Gemini provider validation is blocked: provider credentials are not configured, and collectors remain stopped.

## Stage 3 — AI analytics backend

- [x] Added workspace-scoped usage aggregates and daily/monthly trends with timezone handling.
- [x] Kept estimated and provider-billed costs separate by currency.
- [x] Added subscription-fee and allowance observations without inferring savings or provider quotas.
- [x] Added source receipts and filtered, paginated event exploration.
- [x] Added additive Flyway indexes and H2-backed controller/service/integration coverage.
- [ ] PostgreSQL Testcontainers integration did not execute: the Java Testcontainers client cannot attach to the active Docker Desktop Engine endpoint. The test was skipped. The live development DB was separately started and only received additive Flyway indexes; automated test fixtures stayed isolated.

## Stage 4 — AI analytics frontend

- [x] Added a responsive AI analytics view while retaining the existing cloud billing view.
- [x] Added usage totals/trends, provider/model comparisons, currency-aware costs, subscription/allowance observations, source receipts, and paginated events.
- [x] Added loading, empty, disconnected, and error states; unknown costs are labeled unavailable.
- [x] Added currency and cost-kind presentation tests.

## Stage 5 — Hardening and documentation

- [x] Reviewed workspace scoping, token separation, prompt-content filtering, durable SQLite queues, retry behavior, API compatibility, request limits, and Compose exposure.
- [x] Documented local-MVP limits; shared static tokens are not a public multi-user identity system.
- [x] Updated setup, architecture, migration, and Claude collector guidance.
- [x] Disabled Compose demo-record seeding; direct demo runs and tests retain the seed-on-empty default.

## Stage 6 — Acceptance and live runtime

- [x] Backend `mvnw clean verify`: 65 tests reported, 0 failures, 0 errors, 1 PostgreSQL Testcontainers test skipped. Existing cloud billing regression tests passed.
- [x] Frontend unit tests: 2 files, 7 tests passed.
- [x] Frontend production build passed; Vite reported a 625.21 kB JavaScript chunk warning.
- [x] Compose configuration validation passed.
- [x] Docker images built successfully for backend, frontend, Claude collector, and Gemini collector.
- [x] Git remains on `main`, 0 ahead/behind `origin/main`; changes are uncommitted and unpushed. No workspace `.env` or provider credentials were added.
- [x] Scanned all 44 changed files for common AWS, Gemini, Anthropic, GitHub token, and private-key signatures: 0 matches. A dedicated `gitleaks` binary was not installed.
- [x] Restored the new backend/frontend images. Backend `/api/v1/health` returns HTTP 200; frontend returns HTTP 200 and reports healthy; PostgreSQL reports healthy.
- [x] Verified database/backend/frontend published ports bind to loopback. PostgreSQL uses `127.0.0.1:15432` and still mounts `cloudcost-ai_cloudcost_pgdata`.
- [x] Confirmed Flyway migration version 2 and all four additive analytics indexes on the existing database; no reset or destructive migration ran.
- [x] Compose disables the legacy demo seeder. No provider events or billing imports were submitted. No pre-deployment record-count snapshot exists to attribute any preexisting demo rows.
- [ ] Existing backend has no ingestion-token or analytics-token digest configured; the stopped Gemini collector has neither required token set, and the stopped Claude collector lacks its ingress token. Collector containers were not started.
- [ ] Analytics endpoint returns HTTP 503 until a read-only token digest is configured; collector health and delivery remain untested because collectors are stopped without credentials.
- [ ] Live provider checks remain not run; no provider usage events were created.
