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

Cloud cost analytics are a separate provider-backed path:
React dashboard -> /api/v1/cloud/costs/* -> BillingProviderService -> BillingProvider
                                                         -> DemoBillingProvider (default)
```

## Phase 4 cloud provider boundary
- `BillingProvider` supplies normalized `CloudCostEntry` values. Analytics and API response shaping live in `BillingProviderService`, not the provider.
- `DemoBillingProvider` is deterministic synthetic AWS-shaped data. It is in-memory and is never inserted into PostgreSQL, so restarts cannot duplicate it.
- `BILLING_PROVIDER` defaults to `demo`. At this phase, only demo is implemented. Selecting another value does not create an AWS connection; responses identify the active provider as demo and report the configured value.
- Cloud responses carry provider, simulated status, currency and optional date bounds. Different currencies are filtered before aggregation; no conversion occurs. Date ranges are inclusive and invalid reversed ranges return HTTP 400.
- Monthly and service totals use the same normalized entries, so service breakdowns reconcile. The EC2 increase is deliberately synthetic. Forecasts are illustrative linear average-change estimates and are not AWS predictions.

## Future AWS Cost Explorer implementation
Implement a separate `AwsCostExplorerProvider` behind `BillingProvider`, with explicit enablement and no silent fallback that could be mistaken for live data. Use the AWS SDK Cost Explorer `GetCostAndUsage` operation with `DAILY` or `MONTHLY` granularity and group by `SERVICE`, `REGION`, and optionally `USAGE_TYPE`; normalize results to `CloudCostEntry` while retaining the response currency. The operation's start date is inclusive and end date exclusive, so translate the app's inclusive `to` date to the next day. Cost Explorer uses its own service endpoint/SDK region configuration, distinct from the regions returned as cost dimensions; confirm the SDK endpoint region against AWS's current [API reference](https://docs.aws.amazon.com/aws-cost-management/latest/APIReference/API_GetCostAndUsage.html) at implementation time. Use workload identity/instance or task roles, or an externally supplied assumed role; never store static access keys in the app. A least-privilege policy should grant `ce:GetCostAndUsage` (and only add other Cost Explorer read actions when needed; see the [AWS service authorization reference](https://docs.aws.amazon.com/service-authorization/latest/reference/list_ce.html)). Bound date windows, paginate where supported, cache requests, apply bounded retries with backoff for throttling/transient failures, and return explicit provider errors. Cost Explorer data refreshes at least daily, and current-period data may be delayed or revised; the UI should show the retrieval window and never call provisional totals final. See AWS's [data freshness guidance](https://docs.aws.amazon.com/cost-management/latest/userguide/ce-exploring-data.html). Cost Explorer API requests are chargeable per paginated request, so caching and bounded query volume matter.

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
