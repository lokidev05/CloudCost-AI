# Phase 5 implementation checklist

## Review
- [x] Inspect provider interface, demo implementation, configuration/selection, cloud endpoints, DTOs/analytics, dashboard, Java/Maven versions, tests and documentation.
- [x] Confirm Phase 4 default demo mode and identify prior silent fallback behavior.

## Implementation
- [x] Add AWS SDK Cost Explorer client, explicit AWS provider selection, safe status and typed errors.
- [x] Implement monthly/daily/service/region GetCostAndUsage requests, pagination, mapping, currency checks and date conversion.
- [x] Integrate AWS status/setup/error states in the dashboard without a credential form or demo fallback.
- [x] Add AWS SDK client tests without credentials or network calls; preserve demo and existing features.
- [x] Document least-privilege IAM, CLI profiles, configuration, dates/currency, troubleshooting and live validation.

## Verification
- [x] Run Maven verify (52 tests), frontend tests (5 tests), frontend production build, Compose config and diff checks.
- [x] Checked Docker availability; no Docker engine is running, so Docker-backed integration checks could not run. No live AWS request was made.
- [x] Review changes and commit locally only after available acceptance checks pass; never push.
