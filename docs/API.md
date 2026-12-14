# API quick reference

Base URL: `http://localhost:18080/api/v1` for Docker Compose in this development environment.
The backend host port can be changed with `BACKEND_HOST_PORT` in Docker Compose; update the base URL accordingly. A backend started directly with Spring Boot uses its configured `SERVER_PORT` (8080 by default).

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

## AI usage foundation (Phase 1)

All `/ai/*` endpoints require `Authorization: Bearer <collector-token>`. Configure `AI_INGESTION_TOKEN_SHA256` as the lowercase or uppercase 64-character SHA-256 hex digest of the UTF-8 bytes of a cryptographically random bearer token at least 32 characters long. Give the original bearer token to the collector through a secret manager; only its digest is passed to the backend, and the digest itself cannot be used as a bearer credential. The backend maps an accepted token to the configured `AI_INGESTION_WORKSPACE_ID`; callers cannot select another workspace. When the digest is unset, AI endpoints return `503 AI_INGESTION_NOT_CONFIGURED`; an invalid or missing token returns `401 AI_INGESTION_UNAUTHORIZED`. Do not use a provider API key or OAuth token as this ingestion token.

Batch endpoints accept at most 500 records and are atomic for validation failures. IDs are source-generated UUIDs and must be stable across delivery retries. Duplicate records are not stored again and are reported in the response. Example usage event:

```json
{
  "providerId": "example-provider",
  "sourceId": "approved-collector",
  "events": [{
    "occurredAt": "2026-12-07T12:00:00Z",
    "eventId": "6b4b3b2a-6bb8-4a69-8dce-a7d8e219cb64",
    "modelId": "model-name",
    "inputTokens": 120,
    "outputTokens": 40,
    "cachedInputTokens": 20,
    "cacheCreationTokens": 0,
    "reasoningTokens": 0,
    "durationMs": 850,
    "outcome": "SUCCESS"
  }]
}
```

| Method | Path | Description |
|---|---|---|
| POST | `/ai/usage-events/batch` | Ingest normalized token/request telemetry; contains no prompt or response fields |
| POST | `/ai/pricing-snapshots/batch` | Record source-cited, effective-dated model pricing snapshots |
| GET | `/ai/pricing-snapshots` | List pricing snapshots for the configured workspace |
| POST | `/ai/cost-observations/batch` | Ingest `ESTIMATED` or `PROVIDER_BILLED` cost observations separately from usage events |
| POST | `/ai/allowance-observations/batch` | Store a source-asserted allowance snapshot with explicit provenance; not proof of a supported provider quota API |
| POST | `/ai/subscription-fee-observations/batch` | Store a separate subscription fee observation; never combine with API request costs |
| GET | `/ai/sources` | List source receipt status and last successful batch/event timestamps for the configured workspace |

Batch success returns `providerId`, `sourceId`, `received`, `accepted`, and `duplicates`. Locally calculated `ESTIMATED` costs require a previously ingested pricing snapshot for the same workspace and provider. The authenticated `anthropic` / `claude-code-otel` source may also submit a source-reported estimate without a pricing snapshot; this is the `cost_usd` estimate emitted by Claude Code and is never provider-billed cost. A cost may reference a usage event only within the configured workspace and provider. Currency codes are normalized to uppercase but no conversion is performed. Allowance `resetsAt` is optional and is accepted only as a value provided by the source or explicitly entered by an operator; the backend does not infer resets or plan quotas. Subscription fee observations are separate from API cost observations and record their provenance; they do not establish plan entitlement, quota, or potential savings.

The optional Claude Code collector receives OTLP/HTTP JSON logs, filters for `claude_code.api_request`, and posts normalized events to `/ai/usage-events/batch`. It forwards Claude-reported cost only as `ESTIMATED`. The optional Gemini CLI collector accepts OTLP/HTTP JSON, filters only the documented `gemini_cli.api_response` event, and posts normalized usage events; it creates no cost observations. Both collectors filter content-bearing events. Setup and field limitations are documented in [collector/claude-code/README.md](../collector/claude-code/README.md) and [collector/gemini-cli/README.md](../collector/gemini-cli/README.md).

`/ai/sources` reports `RECEIVING` after an accepted batch and exposes elapsed time since receipt. It does not establish external provider authentication or mark a source stale based on a guessed schedule. No provider-native usage API connector is included; the optional local CLI telemetry collectors are described above.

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
