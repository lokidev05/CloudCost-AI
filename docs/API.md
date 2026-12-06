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
