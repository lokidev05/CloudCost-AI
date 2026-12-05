# CloudCost AI

A local-first cloud cost analytics dashboard. This repository includes:
- Spring Boot REST API (Java 17, Maven)
- PostgreSQL persistence
- CSV billing import
- React + TypeScript + Vite dashboard
- Service/monthly analytics, budget tracking, anomaly detection and basic forecasting
- Rule-based AI-style insights (no paid API required)
- Docker Compose for PostgreSQL and the application stack

> Demo data is synthetic. This project does not connect to an AWS account or represent actual cloud charges. AWS integration can be added later using read-only credentials and the AWS Cost Explorer API.

## Requirements
- Java 17+
- Node.js 20+
- npm (included with Node.js)
- Docker Desktop (recommended), or local PostgreSQL 15+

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
- `POST /api/v1/billing/import` (multipart CSV)
- `GET /api/v1/billing/records`

## Important limitations
- Forecasting is a transparent linear trend estimate, not a financial guarantee.
- Analytics use the backend calendar month and selected billing currency. Amounts in different currencies are kept separate; no currency conversion is performed. The dashboard defaults to USD when available.
- Forecast history fills missing months with zero spend between the first and last billing months for the selected currency.
- Anomaly detection uses a simple service-level threshold against the prior-period average.
- Insights are generated from local rules. No external LLM is called.
- Authentication, multi-tenancy, production-grade authorization, cloud-provider credential management, and live AWS billing ingestion are not included in this MVP.
- Do not put cloud credentials or API keys in source control.

## Suggested next steps
1. Run the app and verify the dashboard.
2. Import your own sanitized billing CSV.
3. Add tests and authentication before exposing it publicly.
4. Implement AWS Cost Explorer integration using a dedicated read-only IAM role.
