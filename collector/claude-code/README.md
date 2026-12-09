# Claude Code telemetry collector

This local receiver accepts Claude Code OTLP logs over OTLP/HTTP JSON at `/v1/logs`, filters for `claude_code.api_request`, stores normalized events in a restricted SQLite retry queue, and forwards them to the Phase 1 API. It accepts `claude_code.api_error` only as a redacted diagnostic count. No prompt, response, tool, raw API body, or arbitrary OTLP attributes are persisted.

## Local setup

Use Python 3.10+; the collector has no third-party package dependencies. Start the backend and configure its verifier as described in the root README. Generate a separate random collector bearer token of at least 32 characters, set `CLOUDCOST_INGESTION_TOKEN` in the collector environment, and configure only its SHA-256 hex digest as backend `AI_INGESTION_TOKEN_SHA256`.

PowerShell example (keep the token in a secret store for regular use):

```powershell
$env:CLOUDCOST_INGESTION_TOKEN = '<random token of at least 32 characters>'
$env:CLOUDCOST_API_BASE = 'http://127.0.0.1:8080/api/v1'
python collector/claude-code/collector.py
```

Configure Claude Code in the same shell before launching it:

```powershell
$env:CLAUDE_CODE_ENABLE_TELEMETRY = '1'
$env:OTEL_LOGS_EXPORTER = 'otlp'
$env:OTEL_EXPORTER_OTLP_LOGS_PROTOCOL = 'http/json'
$env:OTEL_EXPORTER_OTLP_LOGS_ENDPOINT = 'http://127.0.0.1:4318/v1/logs'
$env:OTEL_LOG_USER_PROMPTS = '0'
$env:OTEL_LOG_ASSISTANT_RESPONSES = '0'
$env:OTEL_LOG_TOOL_DETAILS = '0'
$env:OTEL_LOG_TOOL_CONTENT = '0'
$env:OTEL_LOG_RAW_API_BODIES = '0'
claude
```

The receiver binds to `127.0.0.1` by default. `/healthz` reports queue depth, cumulative delivery failures, last successful delivery, and redacted diagnostics from the last 24 hours. Set `CLAUDE_COLLECTOR_DB` to choose the queue file. The collector attempts owner-only directory/file permissions on POSIX systems; use an access-controlled directory and disk encryption where appropriate on other systems.

## Compose

Set `CLOUDCOST_INGESTION_TOKEN` in the shell or a protected environment file and run:

```powershell
docker compose --profile claude-telemetry up --build
```

The Compose port is published on host loopback only. Configure Claude Code’s OTLP logs endpoint to `http://127.0.0.1:4318/v1/logs`. Queue data is stored in the `claude_telemetry_queue` named volume.

## Event and cost handling

`api_request` events map `input_tokens`, `output_tokens`, `cache_read_tokens`, and `cache_creation_tokens` to the Phase 1 token fields. Model, event timestamp, and duration are retained when present. `reasoningTokens` remains null. Event identity uses UUIDv5 over session plus request ID, client request ID, or session plus event sequence, in that preference order. If none is available, the event is dropped with a reason-only diagnostic rather than assigned an unstable ID.

When `cost_usd_micros` or `cost_usd` is present, it is forwarded as an `ESTIMATED` observation from source `claude-code-otel`, never as provider-billed cost. This is Claude Code’s estimate; the collector does not apply a second price calculation. The Phase 1 database has no dedicated request/session ID columns, so identifiers needed for deduplication remain only in the local SQLite queue until acknowledgement.

The official monitoring documentation describes the fields and configuration, but fields vary by Claude Code version and runtime. API errors do not produce usage events. See [Claude Code Monitoring](https://code.claude.com/docs/en/monitoring-usage). This integration consumes logs only; it does not collect prompt or response contents. Claude subscription allowance/quota is unsupported.
