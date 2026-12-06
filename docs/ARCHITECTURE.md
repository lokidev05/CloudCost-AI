# Architecture

```text
React + TypeScript + Recharts
          |
          | HTTP / JSON
          v
Spring Boot REST API
  | Billing service / CSV parser / import fingerprints
  | Analytics service
  | Budget service (CRUD)
          |
          v
      PostgreSQL
```

## Data flow
1. Billing CSV is uploaded to `POST /api/v1/billing/import`.
2. The API validates required columns, row shape, values, duplicate rows, file size, and file digest.
3. Valid rows and their imported-file fingerprint are stored transactionally as `BillingRecord` and `BillingImport` entities. Invalid rows are summarized in the response.
4. Dashboard and analytics endpoints aggregate stored records.
5. Anomaly and forecast endpoints calculate results from historical records.
6. Insights endpoint turns metrics into plain-language recommendations.
7. Budget API supports list, create, replace, and delete operations.

## Database behavior
- PostgreSQL persistence is held in the Compose named volume `cloudcost_pgdata`.
- Hibernate `ddl-auto: update` creates or extends tables and does not drop existing data.
- Demo billing rows and a demo budget are seeded transactionally only when each table is empty.
- Successful CSV contents are fingerprinted with SHA-256 so an exact upload cannot be imported twice. Existing identical rows and repeated rows in a file are reported as rejected.

## Analytics periods and currencies
- Overview current and previous periods use the backend calendar month in its system time zone.
- Analytics accept a currency filter (default `USD`) and only add amounts in that currency.
- The currency list endpoint lets the dashboard select among currencies present in imported records.
- Missing months between a currency's first and last billing months are returned with zero spend; the forecast advances one calendar month at a time.
- Budgets are evaluated only against spend with the same currency. Currency conversion is not implemented.

## Design notes
- Controllers handle HTTP only.
- Services contain business logic.
- Repositories encapsulate database access.
- `BudgetRequest` validates budget writes. Read endpoints currently serialize the public getters of the budget and billing entities.
- The MVP uses one demo workspace and has no authentication. Add user/workspace ownership before production use.
