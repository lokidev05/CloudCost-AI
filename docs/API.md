# API quick reference

Base URL: `http://localhost:8080/api/v1`

| Method | Path | Description |
|---|---|---|
| GET | `/health` | Health check |
| GET | `/dashboard/overview` | Total spend, previous month, change, record count |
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
