# API quick reference

Base URL: `http://localhost:8080/api/v1`

| Method | Path | Description |
|---|---|---|
| GET | `/health` | Health check |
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
`currency` query parameter. It defaults to `USD` for existing clients. Each response
uses records in that currency only; no exchange-rate conversion is performed.
`/analytics/monthly` includes zero-cost month entries between the first and last
month with records for the selected currency, so forecast intervals represent
calendar months. Overview current and previous periods use the backend's calendar
month in its configured system time zone. The overview `recordCount` is scoped to
the selected currency. Recent billing records continue to include all currencies.
