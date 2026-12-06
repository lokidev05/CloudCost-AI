# CloudCost AI

A local-first cloud cost analytics dashboard. This repository includes:
- Spring Boot REST API (Java 17, Maven)
- PostgreSQL persistence
- CSV billing import
- React + TypeScript + Vite dashboard
- Service/monthly analytics, budget tracking, anomaly detection and basic forecasting
- Rule-based AI-style insights (no paid API required)
- Provider-based cloud cost analytics with a deterministic AWS-shaped demo dataset
- Docker Compose for PostgreSQL and the application stack

> Demo data is synthetic. This project does not connect to an AWS account or represent actual cloud charges. AWS integration can be added later using read-only credentials and the AWS Cost Explorer API.

## Cloud billing demo provider (Phase 4)

`BILLING_PROVIDER` defaults to `demo`. The cloud billing APIs use a deterministic synthetic provider with 12 months of USD entries for EC2, S3, RDS, Lambda, CloudFront, EBS, VPC, and ECS. Entries include regions and usage categories, and an intentional EC2 increase to demonstrate anomaly reporting. This is fictional data; no AWS account, credentials, SDK calls, or network connection are used. Changing `BILLING_PROVIDER` does not enable AWS; the active provider remains visibly reported as `demo` until a real implementation is built.

Cloud endpoints are documented in [docs/API.md](docs/API.md), architecture and the future AWS plan are in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Dashboard cloud charts and metrics are fetched from these endpoints. Existing CSV analytics, budgets, and billing records remain available.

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
- Authentication, multi-tenancy, production-grade authorization, cloud-provider credential management, and live AWS billing ingestion are not included in this MVP.
- Do not put cloud credentials or API keys in source control.

## Suggested next steps
1. Import your own sanitized billing CSV.
2. Add authentication and workspace ownership before exposing it publicly.
3. Implement AWS Cost Explorer integration using a dedicated read-only IAM role.
