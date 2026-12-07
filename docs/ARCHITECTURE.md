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
                                                         -> AwsCostExplorerProvider (only when explicitly selected)
```

## Phase 4 cloud provider boundary
- `BillingProvider` supplies normalized `CloudCostEntry` values. Analytics and API response shaping live in `BillingProviderService`, not the provider.
- `DemoBillingProvider` is deterministic synthetic AWS-shaped data. It is in-memory and is never inserted into PostgreSQL, so restarts cannot duplicate it.
- `BILLING_PROVIDER` defaults to `demo`. At this phase, only demo is implemented. Selecting another value does not create an AWS connection; responses identify the active provider as demo and report the configured value.
- Cloud responses carry provider, simulated status, currency and optional date bounds. Different currencies are filtered before aggregation; no conversion occurs. Date ranges are inclusive and invalid reversed ranges return HTTP 400.
- Monthly and service totals use the same normalized entries, so service breakdowns reconcile. The EC2 increase is deliberately synthetic. Forecasts are illustrative linear average-change estimates and are not AWS predictions.

## Phase 5 AWS Cost Explorer provider
- The AWS SDK for Java 2.x Cost Explorer module is managed by its BOM (`2.59.16`). AWS-only Spring beans use `@ConditionalOnProperty`; demo mode does not create an SDK client.
- `BILLING_PROVIDER=aws` selects only `AwsCostExplorerProvider`. An unknown provider value fails startup; it never silently selects demo. AWS mode can start without credentials because client creation makes no request. `/cloud/providers` starts at `AWS_AUTHENTICATION_REQUIRED`; it reports `AWS_CONNECTED` only after a real Cost Explorer response.
- SDK authentication uses `DefaultCredentialsProvider` unless `AWS_PROFILE` explicitly names a profile. SDK chain support includes environment credentials, web identity, shared CLI profiles/SSO, ECS and EC2 roles. The frontend never receives credentials. SDK client and credential resources are closed when the Spring context shuts down.
- The Cost Explorer endpoint region defaults to `us-east-1` (`AWS_REGION`). This API endpoint region is separate from the `REGION` dimension in returned costs.
- Queries use `GetCostAndUsage` with `UnblendedCost`. The `SERVICE` group value is retained verbatim as the service label (no assumption that AWS strings match demo labels); `REGION` is likewise preserved. Daily queries use `DAILY`; monthly totals, service comparisons and regional comparisons use `MONTHLY`.
- App `from` and `to` dates are inclusive; provider queries use a start-inclusive and end-exclusive range, so the AWS `End` is `to + 1 day`. The default monthly period starts at the first day 11 months before the current month and ends today. Daily defaults to the current date and previous 29 days. Current-period results can be partial/estimated.
- Cost Explorer returns the currency in each `MetricValue.Unit`. The provider retains it and refuses to add mixed units. If the requested `currency` differs from the AWS unit, the endpoint returns HTTP 422 with both codes; there is no exchange-rate conversion. When AWS returns no unit for an empty period, the response's `currency` is null rather than an invented value.
- Successful query results are cached by date range, granularity and grouping for 15 minutes; this coalesces duplicate concurrent dashboard requests and limits chargeable Cost Explorer calls. SDK standard retries are bounded to the standard attempt count, with 8-second attempt and 25-second whole-call timeouts. Errors are converted to safe app messages; logs exclude AWS response details and credentials.
- Connection states include `AWS_AUTHENTICATION_REQUIRED`, `AWS_CONFIGURED`, `AWS_CONNECTED`, `AWS_ACCESS_DENIED`, `AWS_REQUEST_INVALID`, and `AWS_UNAVAILABLE`. Authentication, permissions, validation, throttling and transport errors do not fall back to demo.

### Local configuration and IAM

Configuration uses `BILLING_PROVIDER=demo` by default. AWS mode accepts `AWS_REGION` (default `us-east-1`), optional `AWS_PROFILE`, and optional `AWS_BILLING_VIEW_ARN`. `.env.example` contains only non-secret settings. Prefer AWS IAM Identity Center (`aws configure sso --profile cloudcost-readonly`) or temporary role credentials. Do not use root credentials or commit access keys. In Docker Compose, the backend mounts the host's `${USERPROFILE}/.aws` directory read-only at `/aws`, and points `AWS_SHARED_CREDENTIALS_FILE` and `AWS_CONFIG_FILE` to the mounted files. The frontend does not receive AWS credential settings.

For the default account Cost Explorer view, start with this single-action read-only identity policy:

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "ReadCostExplorerUsage",
    "Effect": "Allow",
    "Action": "ce:GetCostAndUsage",
    "Resource": "*"
  }]
}
```

`GetCostAndUsage` supports Billing View resource scoping. If an administrator has already created a Billing View, set its ARN in `AWS_BILLING_VIEW_ARN`; the query includes that ARN and the IAM policy can replace `"*"` with the exact `arn:aws:billing::<account-id>:billingview/<view-id>` resource. See the [AWS action/resource authorization table](https://docs.aws.amazon.com/service-authorization/latest/reference/list_ce.html) and the [GetCostAndUsage API](https://docs.aws.amazon.com/aws-cost-management/latest/APIReference/API_GetCostAndUsage.html). No permission to create or list Billing Views is needed by this app.

Enable Cost Explorer in the AWS Billing and Cost Management console before querying. AWS refreshes cost data at least daily, and current period data may arrive later or be revised; see AWS's [freshness guidance](https://docs.aws.amazon.com/cost-management/latest/userguide/ce-exploring-data.html). Cost Explorer requests are chargeable per paginated request, so the app cache limits repetitive dashboard calls. No live AWS validation is claimed unless `/cloud/providers` reports `AWS_CONNECTED` after a real authenticated query.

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
