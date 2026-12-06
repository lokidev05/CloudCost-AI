# Phase 4 implementation checklist

## Existing application review
- [x] Backend: Spring Boot controllers/services, PostgreSQL repositories, CSV billing import, budget CRUD.
- [x] Analytics: calendar-month/currency scoped monthly and service totals, anomaly threshold, linear forecast, rule insights.
- [x] Billing schema: `BillingRecord` stores date, provider, service, region, usage, cost, currency; existing seed is small and persists only on an empty table.
- [x] Frontend: React dashboard uses `/api/v1` analytics and Recharts; currency picker, import and budgets already exist.
- [x] Configuration and tests: Maven/JUnit plus H2 integration, Vite build, Compose PostgreSQL/backend/frontend; existing test files reviewed.

## Implementation
- [x] Add provider abstraction and deterministic, clearly synthetic AWS-shaped demo dataset.
- [x] Add cloud billing APIs with currency/date filtering, aggregations, insights, anomaly and forecast data.
- [x] Integrate provider status and cloud data into the dashboard while preserving import and budget workflows.
- [x] Document provider boundaries, setup, API, forecast assumptions, and future AWS plan.
- [x] Add coverage for provider, aggregation/filtering, and API contracts, including an HTTP-level H2 demo API integration check.

## Acceptance
- [x] Run Maven verify, frontend build, Compose config validation, and `git diff --check`.
- [x] Review changes and commit only if acceptance checks pass; do not push.

Docker Compose config validates. A Docker-backed PostgreSQL stack smoke test was not run because the Docker daemon is unavailable in this environment.
