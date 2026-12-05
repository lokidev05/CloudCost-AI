# Architecture

```text
React + TypeScript + Recharts
          |
          | HTTP / JSON
          v
Spring Boot REST API
  | Billing service / CSV parser
  | Analytics service
  | Budget service
          |
          v
      PostgreSQL
```

## Data flow
1. Billing CSV is uploaded to `POST /api/v1/billing/import`.
2. The API validates required columns and rows.
3. Valid rows are stored as `BillingRecord` entities.
4. Dashboard and analytics endpoints aggregate stored records.
5. Anomaly and forecast endpoints calculate results from historical records.
6. Insights endpoint turns metrics into plain-language recommendations.

## Design notes
- Controllers handle HTTP only.
- Services contain business logic.
- Repositories encapsulate database access.
- DTOs keep persistence entities out of the API response.
- The MVP uses one demo workspace and has no authentication. Add user/workspace ownership before production use.
