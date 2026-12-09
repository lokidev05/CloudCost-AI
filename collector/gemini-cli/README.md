# Gemini CLI telemetry collector

This optional local collector accepts Gemini CLI OpenTelemetry over authenticated OTLP/HTTP JSON. Only `/v1/logs` can generate usage events; authenticated `/v1/traces` and `/v1/metrics` requests are discarded and acknowledged without being stored, forwarded, or logged. The logs receiver filters for the documented `gemini_cli.api_response` event, stores only normalized token usage in a durable SQLite retry queue, and forwards it to the authenticated AI usage API. It does not retain or forward prompts, responses, tool arguments, user identity, provider credentials, or raw telemetry. The separate OTLP ingress and backend tokens are used only for in-memory authentication and are never queued or logged. No cost observations or pricing data are created.

The collector runs locally and does not use Google Cloud telemetry, require a paid subscription, or make Gemini API requests. Gemini CLI's own authentication and usage terms still apply to requests you choose to make.

## Configure Gemini CLI

Gemini CLI documents telemetry configuration in `.gemini/settings.json`. Enable local telemetry, select the OTLP/HTTP collector and turn off detailed traces and prompt logging:

```json
{
  "telemetry": {
    "enabled": true,
    "target": "local",
    "useCollector": true,
    "otlpEndpoint": "http://127.0.0.1:4319",
    "otlpProtocol": "http",
    "logPrompts": false,
    "traces": false
  }
}
```

Do not put the authentication header in `settings.json`. After setting `GEMINI_OTEL_AUTH_TOKEN`, configure the documented header environment variable in PowerShell; this expands the token into the CLI environment without printing it:

```powershell
$env:GEMINI_TELEMETRY_OTLP_HEADERS = "X-CloudCost-OTLP-Token=$env:GEMINI_OTEL_AUTH_TOKEN"
```

The other documented environment variables are `GEMINI_TELEMETRY_ENABLED=true`, `GEMINI_TELEMETRY_TARGET=local`, `GEMINI_TELEMETRY_USE_COLLECTOR=true`, `GEMINI_TELEMETRY_OTLP_PROTOCOL=http`, `GEMINI_TELEMETRY_OTLP_ENDPOINT=http://127.0.0.1:4319`, `GEMINI_TELEMETRY_LOG_PROMPTS=false`, and `GEMINI_TELEMETRY_TRACES_ENABLED=false`. The collector listens on loopback port `4319` by default; change `GEMINI_OTEL_PORT` if needed.

The collector processes only the `gemini_cli.api_response` event and an explicit allowlist of `model`, `prompt_id`, `session.id`, `status_code`, `duration_ms`, and token-count attributes. Other events (including prompt, API request, tool, and response-content events) are discarded without being queued or forwarded. OTLP batches pass through the local receiver in memory; configure `logPrompts` and `traces` as above to avoid exporting prompt and detailed trace content in the first place.

## Backend and Docker Compose

Set the backend's `AI_INGESTION_TOKEN_SHA256` to the SHA-256 digest of a random backend-ingestion token and provide its raw value only as `CLOUDCOST_INGESTION_TOKEN`. Also set `GEMINI_OTEL_AUTH_TOKEN` to a different random token of at least 32 characters. This second token authenticates Gemini's OTLP requests and must be supplied through `GEMINI_TELEMETRY_OTLP_HEADERS` as shown above; it is never persisted or logged. Never use a Gemini API key or Google OAuth token for either token.

```powershell
$env:CLOUDCOST_INGESTION_TOKEN = '<separate random token of at least 32 characters>'
$env:GEMINI_OTEL_AUTH_TOKEN = '<different random token of at least 32 characters>'
docker compose --profile gemini-telemetry up --build
```

The Compose profile publishes the receiver on host loopback only, requires the separate OTLP ingress token, and uses the separate `gemini_telemetry_queue` volume. It does not modify or share the Claude collector's `claude_telemetry_queue` or PostgreSQL's `cloudcost_pgdata`. `/healthz` reports queue depth, delivery failures, last successful delivery, and redacted reason counts.

## Event mapping and limits

The documented `gemini_cli.api_response` event supplies `model`, `prompt_id`, `status_code`, `duration_ms`, `input_token_count`, `output_token_count`, `cached_content_token_count`, and `thoughts_token_count`. Those fields map to model, outcome, duration, input/output/cached/reasoning tokens. Missing values remain null; `tool_token_count` and `total_token_count` are not mapped. The OTLP log timestamp is required. A stable UUIDv5 event ID is derived from the session ID (when present), prompt ID, and timestamp; raw correlation identifiers are not sent to the backend or stored in SQLite.

The collector does not infer a price, subscription fee, or provider-billed amount. Its source ID is `gemini-cli-otel` and provider ID is `google`. Receipt in CloudCost confirms only that normalized telemetry reached this app; it does not prove provider billing or Gemini API authentication.

Documentation: [Gemini CLI observability with OpenTelemetry](https://geminicli.com/docs/cli/telemetry/) and its [official telemetry schema source](https://github.com/google-gemini/gemini-cli/blob/main/docs/cli/telemetry.md).
