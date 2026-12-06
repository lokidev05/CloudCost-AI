# API quick reference

Base URL: `http://localhost:8080/api/v1`
The backend host port can be changed with `BACKEND_HOST_PORT` in Docker Compose; update the base URL accordingly.

| Method | Path | Description |
|---|---|---|
| GET | `/health` | API and PostgreSQL health check (`503` if PostgreSQL is unavailable) |
| GET | `/dashboard/overview` | Total spend, previous month, change, record count |
| GET | `/analytics/currencies` | Distinct currencies present in billing data |
| GET | `/analytics/monthly` | Monthly spend series |
| GET | `/analytics/services` | Spend grouped by service |
| GET | `/analytics/anomalies` | Service spend anomalies |
| GET | `/analytics/forecast` | Simple next-month estimate |
| GET | `/insights` | Rule-based recommendations |
| GET | `/cloud/providers` | Active cloud provider and simulation status |
| GET | `/cloud/costs/overview` | Provider-scoped cloud spend summary and month comparison |
| GET | `/cloud/costs/monthly` | Cloud monthly spend series |
| GET | `/cloud/costs/services` | Cloud spend grouped by service |
| GET | `/cloud/costs/regions` | Cloud spend grouped by region |
| GET | `/cloud/costs/daily` | Cloud spend grouped by day |
| GET | `/cloud/costs/insights` | Cloud anomalies and illustrative forecast |
| GET | `/billing/records` | Recent billing rows |
| POST | `/billing/import` | Import CSV (`file` form field) |
| GET | `/budgets` | List budgets |
| POST | `/budgets` | Create budget JSON |
| PUT | `/budgets/{id}` | Replace a budget's name, limit, and currency |
| DELETE | `/budgets/{id}` | Delete a budget |

Budget names are required (up to 120 characters), monthly limits must be positive with at most two fractional digits, and currency values must be three letters. Create returns `201`, update returns `200`, delete returns `204`, and an unknown budget ID returns `404`.

Budget JSON:
```json
{
  "name": "Monthly cloud budget",
  "monthlyLimit": 500.00,
  "currency": "USD"
}
```

Analytics endpoints (`/dashboard/overview`, `/analytics/monthly`, `/analytics/services`,
`/analytics/anomalies`, `/analytics/forecast`, and `/insights`) accept an optional
three-letter `currency` query parameter. It defaults to `USD` for existing clients; other formats return `400`. Each response
uses records in that currency only; no exchange-rate conversion is performed.
`/analytics/monthly` includes zero-cost month entries between the first and last
month with records for the selected currency, so forecast intervals represent
calendar months. Overview current and previous periods use the backend's calendar
month in its configured system time zone. The overview `recordCount` is scoped to
the selected currency. Recent billing records continue to include all currencies.

CSV uploads use multipart field `file`. They accept UTF-8 CSVs up to 10 MB and 50,000 rows with required case-insensitive headers `date,provider,service,region,usage,cost,currency`; extra columns are ignored. Valid rows may be imported while invalid rows are returned in `errors`, alongside `imported` and `rejected` counts. Empty files or invalid headers return `400`, repeated exact file content returns `409`, and uploads over the configured size limit return `413`. Successfully imported rows and their file fingerprint are stored transactionally.
The duplicate-upload `409` response includes `imported: 0` and a rejected count for rows in the previous attempt; no rows are written again.

Cloud cost endpoints accept `currency` (three letters, default `USD`) and optional inclusive ISO dates `from` and `to`. Reversed or malformed ranges return `400`. Without dates, monthly endpoints use the first day 11 months before the current month through today; daily uses today and the previous 29 days. AWS requests translate inclusive `to` to Cost Explorer's exclusive `End` by adding one day.

Responses include `provider`, `simulated`, nullable `currency`, `requestedCurrency`, date bounds, and `data`. `/cloud/providers` reports the selected provider and connection state. Demo mode reports `simulated: true`; AWS results report `simulated: false` only after Cost Explorer returns successfully. Demo dataset services include EC2, S3, RDS, Lambda, CloudFront, EBS, VPC and ECS. The controlled EC2 spike exists only in demo data. AWS uses `UnblendedCost`, and preserves the service and region labels returned by AWS. Monthly comparisons use monthly granularity; daily data uses daily granularity. Anomaly and forecast calculations remain illustrative summaries of returned data, not predictions of AWS charges.

AWS currency is determined by the Cost Explorer metric unit. There is no currency conversion. If the requested currency differs from the returned unit, the request returns `422` with `requestedCurrency` and `actualCurrency`; for an empty AWS result the `currency` is null because AWS provided no unit. AWS mode never substitutes demo data. `/cloud/providers` states include `AWS_AUTHENTICATION_REQUIRED`, `AWS_CONFIGURED`, `AWS_CONNECTED`, `AWS_ACCESS_DENIED`, `AWS_REQUEST_INVALID`, and `AWS_UNAVAILABLE`. A deliberate query (the dashboard's **Test AWS access** button) checks credentials. Access denied returns `403`, authentication required returns `503`, and invalid requests return `400`; throttling and service/network unavailability return `503`.

AWS setup, IAM policy, profile configuration and status details are documented in [ARCHITECTURE.md](ARCHITECTURE.md). Cost Explorer may return data with a delay; current period values can be partial or revised. Successful Cost Explorer query results are cached for 15 minutes.

Example partial import response:
```json
{
  "imported": 2,
  "rejected": 1,
  "errors": ["Row 4: cost cannot be negative."],
  "errorsTruncated": false,
  "message": "Import completed with rejected rows. Review the row details."
}
```
