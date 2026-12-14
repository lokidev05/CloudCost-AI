#!/usr/bin/env python3
"""Local OTLP/HTTP JSON receiver and durable CloudCost AI forwarder."""
from __future__ import annotations

import json
import hmac
import math
import os
import re
import sqlite3
import threading
import time
import uuid
from contextlib import contextmanager
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import Request, urlopen

NAMESPACE = uuid.UUID("a4711d3f-6ca8-5b3a-83ec-b23bcdd68994")
SOURCE_ID = "claude-code-otel"
PROVIDER_ID = "anthropic"
MAX_BODY = 2 * 1024 * 1024
MAX_BATCH = 100


def env(name: str, default: str) -> str:
    return os.environ.get(name, default)


def timestamp(value) -> str | None:
    if value is None:
        return None
    if isinstance(value, str) and value.isdigit():
        value = int(value)
    if isinstance(value, int):  # OTLP timeUnixNano
        try:
            return datetime.fromtimestamp(value / 1_000_000_000, timezone.utc).isoformat().replace("+00:00", "Z")
        except (OverflowError, OSError, ValueError):
            return None
    if isinstance(value, str):
        try:
            parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
            if parsed.tzinfo is None:
                parsed = parsed.replace(tzinfo=timezone.utc)
            return parsed.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")
        except (OverflowError, OSError, ValueError):
            return None
    return None


def any_value(value):
    """Decode only primitive OTLP attributes; never retain or print arbitrary payloads."""
    if not isinstance(value, dict):
        return value
    for key in ("stringValue", "intValue", "doubleValue", "boolValue"):
        if key in value:
            return value[key]
    if "bytesValue" in value or "arrayValue" in value or "kvlistValue" in value:
        return None
    return None


USAGE_ATTRIBUTES = {"event.timestamp", "event.sequence", "model", "input_tokens", "output_tokens",
                   "cache_read_tokens", "cache_creation_tokens", "duration_ms", "request_id",
                   "client_request_id", "session.id", "cost_usd", "cost_usd_micros"}


def attributes(items, allowed=None) -> dict:
    if isinstance(items, dict):  # OTLP JSON may represent attributes as a map
        return {k: any_value(v) for k, v in items.items() if allowed is None or k in allowed}
    result = {}
    for item in items or []:
        if (isinstance(item, dict) and isinstance(item.get("key"), str) and
                (allowed is None or item["key"] in allowed)):
            result[item["key"]] = any_value(item.get("value"))
    return result


def deterministic_id(session: str | None, request_id: str | None,
                     client_request_id: str | None, sequence) -> str | None:
    # Include session to avoid collisions across unrelated Claude Code users/sessions.
    if request_id:
        identity = f"session:{session or ''}|request:{request_id}"
    elif client_request_id:
        identity = f"session:{session or ''}|client:{client_request_id}"
    elif session and sequence is not None:
        identity = f"session:{session}|sequence:{sequence}"
    else:
        return None
    return str(uuid.uuid5(NAMESPACE, f"{PROVIDER_ID}|{SOURCE_ID}|{identity}"))


def normalize(record: dict) -> tuple[dict | None, dict | None, str | None]:
    name = record.get("eventName") or record.get("name")
    if not name:
        name = attributes(record.get("attributes"), {"event.name"}).get("event.name")
    if name == "claude_code.api_error":
        return None, None, "api_error"
    if name != "claude_code.api_request":
        return None, None, None
    # Decode only the documented usage allowlist. Content-bearing attributes are never read
    # into the normalized record or queue, even if a Claude Code setting enables them.
    attrs = attributes(record.get("attributes"), USAGE_ATTRIBUTES)

    event_time = timestamp(attrs.get("event.timestamp")) or timestamp(record.get("timeUnixNano"))
    if not event_time:
        return None, None, "missing_timestamp"
    session = attrs.get("session.id")
    request_id = attrs.get("request_id")
    client_request_id = attrs.get("client_request_id")
    sequence = attrs.get("event.sequence")
    event_id = deterministic_id(session, request_id, client_request_id, sequence)
    if not event_id:
        return None, None, "missing_stable_identity"

    def count(key):
        value = attrs.get(key)
        if value is None:
            return None
        try:
            parsed = int(value)
            return parsed if 0 <= parsed <= 9_223_372_036_854_775_807 else None
        except (TypeError, ValueError):
            return None

    usage = {
        "occurredAt": event_time,
        "eventId": event_id,
        "modelId": attrs.get("model") if isinstance(attrs.get("model"), str) and
                   len(attrs["model"]) <= 160 and re.fullmatch(r"[A-Za-z0-9._:/-]+", attrs["model"]) else None,
        "inputTokens": count("input_tokens"),
        "outputTokens": count("output_tokens"),
        "cachedInputTokens": count("cache_read_tokens"),
        "cacheCreationTokens": count("cache_creation_tokens"),
        "reasoningTokens": None,
        "durationMs": count("duration_ms"),
        "outcome": "SUCCESS",
    }
    if not any(usage[key] is not None for key in
               ("inputTokens", "outputTokens", "cachedInputTokens", "cacheCreationTokens")):
        return None, None, "missing_token_counts"

    cost_value = attrs.get("cost_usd_micros")
    if cost_value is not None:
        try:
            amount = int(cost_value) / 1_000_000
        except (TypeError, ValueError):
            amount = None
    else:
        try:
            amount = float(attrs["cost_usd"]) if attrs.get("cost_usd") is not None else None
        except (TypeError, ValueError):
            amount = None
    cost = None
    if amount is not None and math.isfinite(amount) and amount >= 0:
        cost = {
            "observedAt": event_time,
            "observationId": event_id,
            "kind": "ESTIMATED",
            "amount": amount,
            "currency": "USD",
        }
    # Correlation metadata is retained only in the local queue, not the Phase 1 API event.
    meta = {"sessionId": session, "requestId": request_id,
            "clientRequestId": client_request_id, "eventSequence": sequence}
    return usage, cost, json.dumps(meta, separators=(",", ":"))


class Store:
    def __init__(self, path):
        self.path = path
        os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
        self.lock = threading.Lock()
        with self.database() as db:
            db.execute("PRAGMA journal_mode=WAL")
            db.execute("CREATE TABLE IF NOT EXISTS pending (id INTEGER PRIMARY KEY, kind TEXT NOT NULL, body TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, due REAL NOT NULL DEFAULT 0)")
            db.execute("CREATE UNIQUE INDEX IF NOT EXISTS ux_pending_kind_identity ON pending(kind, json_extract(body, '$.events[0].eventId')) WHERE kind='usage'")
            db.execute("CREATE UNIQUE INDEX IF NOT EXISTS ux_pending_cost_identity ON pending(kind, json_extract(body, '$.observations[0].observationId')) WHERE kind='cost'")
            db.execute("CREATE TABLE IF NOT EXISTS diagnostics (id INTEGER PRIMARY KEY, code TEXT NOT NULL, at REAL NOT NULL)")
            db.execute("CREATE TABLE IF NOT EXISTS stats (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.execute("INSERT OR IGNORE INTO stats(key,value) VALUES ('last_success','')")
            db.execute("INSERT OR IGNORE INTO stats(key,value) VALUES ('delivery_failures','0')")

    def connect(self):
        db = sqlite3.connect(self.path, timeout=10)
        db.execute("PRAGMA busy_timeout=10000")
        return db

    @contextmanager
    def database(self):
        db = self.connect()
        try:
            yield db
            db.commit()
        except Exception:
            db.rollback()
            raise
        finally:
            db.close()

    def diagnostic(self, code):
        with self.lock, self.database() as db:
            db.execute("INSERT INTO diagnostics(code,at) VALUES (?,?)", (code, time.time()))
            db.execute("DELETE FROM diagnostics WHERE id NOT IN (SELECT id FROM diagnostics ORDER BY id DESC LIMIT 1000)")

    def enqueue(self, usage, cost, meta):
        with self.lock, self.database() as db:
            if usage:
                doc = {"providerId": PROVIDER_ID, "sourceId": SOURCE_ID, "events": [usage], "metadata": meta}
                db.execute("INSERT OR IGNORE INTO pending(kind,body,due) VALUES ('usage',?,0)",
                           (json.dumps(doc, separators=(",", ":")),))
            if cost:
                doc = {"providerId": PROVIDER_ID, "sourceId": SOURCE_ID, "observations": [cost]}
                db.execute("INSERT OR IGNORE INTO pending(kind,body,due) VALUES ('cost',?,0)",
                           (json.dumps(doc, separators=(",", ":")),))

    def batch(self, kind):
        with self.lock, self.database() as db:
            rows = db.execute("SELECT id,body,attempts FROM pending WHERE kind=? AND due<=? ORDER BY id LIMIT ?",
                              (kind, time.time(), MAX_BATCH)).fetchall()
            if not rows:
                return []
            docs = [json.loads(row[1]) for row in rows]
            key = "events" if kind == "usage" else "observations"
            body = {"providerId": PROVIDER_ID, "sourceId": SOURCE_ID,
                    key: [doc[key][0] for doc in docs]}
            # Return queue ids and attempts alongside the combined API body.
            return [(r[0], r[2]) for r in rows], body

    def success(self, ids):
        with self.lock, self.database() as db:
            db.executemany("DELETE FROM pending WHERE id=?", [(i,) for i in ids])
            db.execute("UPDATE stats SET value=? WHERE key='last_success'", (datetime.now(timezone.utc).isoformat(),))

    def failed(self, ids, attempts):
        with self.lock, self.database() as db:
            for (row_id, _), count in zip(ids, attempts):
                delay = min(300, 2 ** min(count + 1, 8))
                db.execute("UPDATE pending SET attempts=attempts+1,due=? WHERE id=?", (time.time() + delay, row_id))
            db.execute("UPDATE stats SET value=CAST(value AS INTEGER)+1 WHERE key='delivery_failures'")

    def status(self):
        with self.lock, self.database() as db:
            depth = db.execute("SELECT COUNT(*) FROM pending").fetchone()[0]
            failures = int(db.execute("SELECT value FROM stats WHERE key='delivery_failures'").fetchone()[0])
            last = db.execute("SELECT value FROM stats WHERE key='last_success'").fetchone()[0]
            diag = db.execute("SELECT code,COUNT(*) FROM diagnostics WHERE at>? GROUP BY code",
                              (time.time() - 86400,)).fetchall()
            return {"status": "ok", "queueDepth": depth, "deliveryFailures": failures,
                    "lastSuccessfulDelivery": last or None,
                    "diagnosticsLast24Hours": dict(diag)}


class Forwarder(threading.Thread):
    def __init__(self, store):
        super().__init__(daemon=True)
        self.store = store

    def run(self):
        while True:
            did_work = False
            for kind in ("usage", "cost"):
                did_work = self.deliver_once(kind) or did_work
            if not did_work:
                time.sleep(0.5)

    def deliver_once(self, kind):
        result = self.store.batch(kind)
        if not result:
            return False
        rows, body = result
        try:
            ack = send_batch(kind, body)
            field = "events" if kind == "usage" else "observations"
            if (ack.get("received") != len(body[field]) or
                    ack.get("accepted", 0) + ack.get("duplicates", 0) != len(body[field])):
                raise RuntimeError("backend acknowledgement did not account for the full batch")
            self.store.success([row[0] for row in rows])
        except Exception:
            self.store.failed(rows, [row[1] for row in rows])
        return True


def send_batch(kind, body):
    token = env("CLOUDCOST_INGESTION_TOKEN", "")
    if len(token) < 32:
        raise RuntimeError("collector token is not configured")
    path = "/ai/usage-events/batch" if kind == "usage" else "/ai/cost-observations/batch"
    request = Request(env("CLOUDCOST_API_BASE", "http://127.0.0.1:8080/api/v1") + path,
                      data=json.dumps(body).encode(), method="POST",
                      headers={"Content-Type": "application/json", "Authorization": "Bearer " + token})
    with urlopen(request, timeout=10) as response:
        return json.loads(response.read(64 * 1024))


def required_otlp_token():
    token = env("CLAUDE_COLLECTOR_OTLP_TOKEN", "")
    if len(token) < 32:
        raise RuntimeError(
            "CLAUDE_COLLECTOR_OTLP_TOKEN must be a separate random token of at least 32 characters")
    return token


class Handler(BaseHTTPRequestHandler):
    store: Store
    otlp_token: str | None = None

    def log_message(self, fmt, *args):
        # Default HTTP access logs can include attacker-controlled request paths.
        pass

    def respond(self, code, value):
        raw = json.dumps(value).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self):
        if self.path != "/healthz":
            return self.respond(404, {"error": "not found"})
        self.respond(200, self.store.status())

    def do_POST(self):
        if self.path != "/v1/logs":
            return self.respond(404, {"error": "not found"})
        supplied_token = self.headers.get("X-CloudCost-OTLP-Token", "")
        if (not isinstance(self.otlp_token, str) or len(self.otlp_token) < 32 or
                not hmac.compare_digest(self.otlp_token, supplied_token)):
            self.close_connection = True
            try:
                length = int(self.headers.get("Content-Length", "-1"))
            except ValueError:
                length = -1
            if 0 <= length <= MAX_BODY:
                remaining = length
                while remaining:
                    chunk = self.rfile.read(min(65536, remaining))
                    if not chunk:
                        break
                    remaining -= len(chunk)
            self.send_response(401)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Connection", "close")
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        try:
            length = int(self.headers.get("Content-Length", "-1"))
            if length < 0 or length > MAX_BODY:
                return self.respond(413, {"error": "payload too large"})
            document = json.loads(self.rfile.read(length))
            seen = 0
            for resource in document.get("resourceLogs", []):
                for scope in resource.get("scopeLogs", []):
                    for record in scope.get("logRecords", []):
                        usage, cost, diagnostic = normalize(record)
                        if usage:
                            self.store.enqueue(usage, cost, diagnostic)
                            seen += 1
                        elif diagnostic:
                            self.store.diagnostic(diagnostic)
            self.respond(200, {"partialSuccess": {}, "acceptedUsageEvents": seen})
        except (ValueError, TypeError, KeyError):
            self.respond(400, {"error": "invalid OTLP JSON"})


def main():
    otlp_token = required_otlp_token()
    db_path = env("CLAUDE_COLLECTOR_DB", "./data/claude-code-telemetry.sqlite3")
    try:
        os.chmod(os.path.dirname(os.path.abspath(db_path)), 0o700)
    except OSError:
        pass
    store = Store(db_path)
    try:
        os.chmod(db_path, 0o600)
    except OSError:
        pass
    Handler.store = store
    Handler.otlp_token = otlp_token
    Forwarder(store).start()
    server = ThreadingHTTPServer((env("CLAUDE_COLLECTOR_HOST", "127.0.0.1"),
                                  int(env("CLAUDE_COLLECTOR_PORT", "4318"))), Handler)
    server.serve_forever()


if __name__ == "__main__":
    main()
