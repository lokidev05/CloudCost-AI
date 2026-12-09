# CloudCost AI

A local-first cloud cost analytics dashboard. This repository includes:
- Spring Boot REST API (Java 17, Maven)
- PostgreSQL persistence
- CSV billing import
- React + TypeScript + Vite dashboard
- Service/monthly analytics, budget tracking, anomaly detection and basic forecasting
- Rule-based AI-style insights (no paid API required)
- Provider-based cloud cost analytics with a deterministic AWS-shaped demo dataset
- Provider-independent AI usage ingestion foundation with optional Claude Code and Gemini CLI OTel collectors
- Docker Compose for PostgreSQL and the application stack

> Demo data is synthetic. AWS Cost Explorer is optional and is used only when `BILLING_PROVIDER=aws`; the app never claims a connection until an authenticated Cost Explorer request succeeds.

## Cloud billing providers

`BILLING_PROVIDER` defaults to `demo`. Demo mode uses deterministic synthetic AWS-shaped data and needs no AWS account, credentials, SDK client, or network request. `BILLING_PROVIDER=aws` selects the real AWS Cost Explorer provider; missing or rejected credentials never fall back to demo. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for AWS setup, restricted IAM policy, currency behavior, and operational details.

AWS API results are fetched on demand and cached for 15 minutes to limit Cost Explorer calls. `UnblendedCost` is used. The AWS-reported currency is preserved; unsupported requested currencies return HTTP 422 and are never converted. `/cloud/providers` reports `AWS_AUTHENTICATION_REQUIRED` until a request succeeds and `AWS_CONNECTED` only after a real successful response.

The safe configuration template is [.env.example](.env.example). Copy it to `.env` if desired; never put provider credentials or the AI ingestion token in source control. Local AWS CLI profiles are read by the SDK when the backend runs locally. Docker Compose mounts the backend's host `.aws` folder read-only at `/aws`. The frontend receives no AWS or AI ingestion credentials.

### AI usage ingestion foundation

The shared AI ingestion endpoints accept authenticated, workspace-scoped usage batches, cost observations, pricing snapshots, and explicitly sourced allowance observations. Optional collectors are documented at [collector/claude-code](collector/claude-code/README.md) and [collector/gemini-cli](collector/gemini-cli/README.md). Configure `AI_INGESTION_TOKEN_SHA256` with the SHA-256 hex digest of a separate random bearer token of at least 32 characters; provide the raw token only to a collector. The backend receives only the verifier, and AI endpoints are disabled while it is unset. Claude Code's reported cost remains `ESTIMATED`; Gemini CLI telemetry creates usage events only, with no inferred or fabricated costs. Subscription quota tracking is not supported. See [docs/API.md](docs/API.md) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

### Configure local AWS access

1. In AWS Billing and Cost Management, open Cost Explorer once to enable it for the account. Its initial cost data can take time to populate.
2. Create a restricted IAM identity/role with only `ce:GetCostAndUsage`. A sample policy and optional Billing View scoping are in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
3. Prefer IAM Identity Center or another short-lived profile:

   ```powershell
   aws configure sso --profile cloudcost-readonly
   aws sso login --profile cloudcost-readonly
   ```

4. Start the backend with `BILLING_PROVIDER=aws`, `AWS_PROFILE=cloudcost-readonly`, and `AWS_REGION=us-east-1`. Leave `AWS_PROFILE` unset to use the SDK default credential chain (environment credentials, web identity, shared profile, ECS or EC2 role credentials).
5. Select **Test AWS access** in the dashboard. A successful request changes status to `AWS_CONNECTED`; missing credentials and permission failures are shown without substituting demo costs.
6. To switch back, set `BILLING_PROVIDER=demo` and restart the backend.

Live AWS validation is an explicit manual step and was not run as part of the automated test suite.

## Requirements
- Java 17+
- Node.js 20+
- npm (included with Node.js)
- Docker Desktop (recommended), or local PostgreSQL 15+

## Architecture and database behavior

The React/Vite dashboard calls a Spring Boot REST API. The API validates billing CSVs, runs analytics and budget operations, and stores billing rows, budgets, and successful import fingerprints in PostgreSQL. Docker Compose keeps PostgreSQL data in the named `cloudcost_pgdata` volume.

Hibernate uses `ddl-auto: update` to create or extend the schema without dropping existing tables or rows. Demo billing rows and a monthly budget are seeded only when their respective tables are empty. Imports and seed operations are transactional. To retain application data, do not remove the Compose volume when stopping the stack.

Compose defaults (`cloudcost_db`, user `postgres`, password `postgres`) are for local development only. Set `POSTGRES_DB`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` through an ignored `.env` file or the shell for a local custom database. Do not commit real credentials or use the defaults outside a local environment.
Changing these initialization variables does not change credentials in an already initialized PostgreSQL volume; use the credentials that initialized that volume.

## Quick start with Docker
From the project root:
```bash
docker compose up --build
```
Then open:
- Frontend: http://localhost:5173
- Backend health: http://localhost:8080/api/v1/health
- API docs are described in `docs/API.md`

If those host ports are already in use, set alternate ports before starting Compose. For example, in PowerShell:
```powershell
$env:POSTGRES_HOST_PORT = "5433"
$env:BACKEND_HOST_PORT = "8081"
$env:FRONTEND_HOST_PORT = "5173"
docker compose up --build
```
The frontend API URL follows `BACKEND_HOST_PORT` automatically.

Docker starts PostgreSQL, backend and frontend. The backend seeds sample billing rows and a demo budget on first startup when the database is empty.

## Run without Docker
1. Create database:
```sql
CREATE DATABASE cloudcost_db;
```
2. Backend:
```bash
cd backend
# Windows
.\mvnw.cmd spring-boot:run
# macOS/Linux
./mvnw spring-boot:run
```
3. Frontend in another terminal:
```bash
cd frontend
npm ci
npm run dev
```
4. Set backend environment variables if needed:
```text
DB_URL=jdbc:postgresql://localhost:5432/cloudcost_db
DB_USER=postgres
DB_PASSWORD=postgres
```

## CSV format
Required headers (case-insensitive): `date,provider,service,region,usage,cost,currency`
Example:
```csv
date,provider,service,region,usage,cost,currency
2026-11-01,AWS,Amazon EC2,ap-south-1,120,45.50,USD
```
Dates use `YYYY-MM-DD`; cost must be numeric and non-negative.

Uploads must be UTF-8 CSVs no larger than 10 MB and 50,000 data rows. Required headers are case-insensitive; extra columns are allowed. Empty required values, malformed rows, invalid dates/numbers, negative usage or costs, and repeated billing rows are reported with row details. Valid rows can be imported alongside rejected rows, and the response includes imported/rejected counts. An exact file upload that has already imported at least one row is rejected with HTTP 409 and a duplicate-row count. Billing rows already present in the database are reported as rejected. No invalid row is silently discarded.

## Main endpoints
- `GET /api/v1/health`
- `GET /api/v1/dashboard/overview`
- `GET /api/v1/analytics/monthly`
- `GET /api/v1/analytics/services`
- `GET /api/v1/analytics/anomalies`
- `GET /api/v1/analytics/forecast`
- `GET /api/v1/insights`
- `GET /api/v1/cloud/providers`
- `GET /api/v1/cloud/costs/overview`, `/monthly`, `/daily`, `/services`, `/regions`, `/insights`
- `GET /api/v1/budgets`
- `POST /api/v1/budgets`
- `PUT /api/v1/budgets/{id}`
- `DELETE /api/v1/budgets/{id}`
- `POST /api/v1/billing/import` (multipart CSV)
- `GET /api/v1/billing/records`

The health endpoint checks PostgreSQL as well as the API process and returns HTTP 503 when the database cannot be reached. Request validation errors return HTTP 400, missing resources return 404, duplicate file uploads return 409, and oversized CSV uploads return 413.

## Verification

Run backend tests and the isolated JPA integration test (H2 in PostgreSQL compatibility mode):
```powershell
cd backend
.\mvnw.cmd -B clean verify
```

Run the frontend production build:
```powershell
cd frontend
npm ci
npm.cmd run build
npm.cmd test
```

Validate Compose from the repository root:
```powershell
docker compose config --quiet
```

For PostgreSQL-backed integration checks, start the Compose stack and exercise `/api/v1/health`, billing import, budget CRUD, and dashboard requests. Phase 3 verification used a separate Compose project and volume so existing local application data was preserved.

## Important limitations
- Forecasting is a transparent linear trend estimate, not a financial guarantee.
- Analytics use the backend calendar month and selected billing currency. Amounts in different currencies are kept separate; no currency conversion is performed. The dashboard defaults to USD when available.
- Forecast history fills missing months with zero spend between the first and last billing months for the selected currency.
- Anomaly detection uses a simple service-level threshold against the prior-period average.
- Insights are generated from local rules. No external LLM is called.
- Schema changes currently use Hibernate `ddl-auto: update`; no versioned migration tool is included.
- The H2 integration test covers JPA/service persistence behavior; PostgreSQL runtime behavior is checked through Docker Compose.
- Authentication, multi-tenancy, and production-grade authorization are not included in this MVP. AWS credentials are resolved only by the backend AWS SDK and never sent by the frontend.
- Do not put cloud credentials or API keys in source control.

## Suggested next steps
1. Import your own sanitized billing CSV.
2. Add authentication and workspace ownership before exposing it publicly.
3. Add account/workspace isolation before exposing cost data to multiple users.
