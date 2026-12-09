#!/usr/bin/env python3
"""Privacy-filtered Gemini CLI OTLP receiver and durable usage forwarder."""
from __future__ import annotations

import json
import hmac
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

NAMESPACE = uuid.UUID("c29ef127-65c6-5f71-a115-14125b576588")
SOURCE_ID = "gemini-cli-otel"
PROVIDER_ID = "google"
MAX_BODY = 2 * 1024 * 1024
MAX_BATCH = 100
MAX_TOKEN_COUNT = 9_223_372_036_854_775_807
USAGE_ATTRIBUTES = {
    "model",
    "prompt_id",
    "session.id",
    "status_code",
    "duration_ms",
    "input_token_count",
    "output_token_count",
    "cached_content_token_count",
    "thoughts_token_count",
}
DIAGNOSTICS = {
    "missing_timestamp",
    "missing_prompt_id",
    "missing_token_counts",
    "delivery_failure",
}


def env(name: str, default: str) -> str:
    return os.environ.get(name, default)


def any_value(value):
    """Decode only scalar OTLP values; never materialize arbitrary attributes."""
    if not isinstance(value, dict):
        return value if isinstance(value, (str, int, float, bool)) else None
    for key in ("stringValue", "intValue", "doubleValue", "boolValue"):
        if key in value:
            return value[key]
    return None


def attributes(items, allowed) -> dict:
    if isinstance(items, dict):
        return {key: any_value(value) for key, value in items.items() if key in allowed}
    result = {}
    for item in items or []:
        if (isinstance(item, dict) and isinstance(item.get("key"), str)
                and item["key"] in allowed):
            result[item["key"]] = any_value(item.get("value"))
    return result


def event_name(record: dict) -> str | None:
    for value in (record.get("eventName"), record.get("name")):
        if value in ("gemini_cli.api_response", "gemini_cli.api_request",
                     "gemini_cli.api_error"):
            return value
    body = record.get("body")
    if isinstance(body, str) and body in (
            "gemini_cli.api_response", "gemini_cli.api_request", "gemini_cli.api_error"):
        return body
    if isinstance(body, dict) and body.get("stringValue") in (
            "gemini_cli.api_response", "gemini_cli.api_request", "gemini_cli.api_error"):
        return body["stringValue"]
    return attributes(record.get("attributes"), {"event.name"}).get("event.name")


def timestamp(value) -> str | None:
    if isinstance(value, bool):
        return None
    try:
        nanos = int(value)
        if nanos <= 0:
            return None
        seconds, remainder = divmod(nanos, 1_000_000_000)
        instant = datetime.fromtimestamp(seconds, timezone.utc).replace(
            microsecond=remainder // 1_000)
        return instant.isoformat(timespec="microseconds").replace("+00:00", "Z")
    except (OverflowError, OSError, TypeError, ValueError):
        return None


def count(value) -> int | None:
    if isinstance(value, bool) or value is None:
        return None
    try:
        parsed = int(value)
        if isinstance(value, float) and not value.is_integer():
            return None
        return parsed if 0 <= parsed <= MAX_TOKEN_COUNT else None
    except (TypeError, ValueError, OverflowError):
        return None


def correlation_id(session_id, prompt_id, occurred_at) -> str | None:
    if not isinstance(prompt_id, str) or not prompt_id:
        return None
    if session_id is not None and not isinstance(session_id, str):
        return None
    identity = f"{session_id or ''}|{prompt_id}|{occurred_at}"
    return str(uuid.uuid5(NAMESPACE, f"{PROVIDER_ID}|{SOURCE_ID}|{identity}"))


def normalize(record: dict, resource_attributes=None) -> tuple[dict | None, str | None]:
    if not isinstance(record, dict) or event_name(record) != "gemini_cli.api_response":
        return None, None

    attrs = attributes(record.get("attributes"), USAGE_ATTRIBUTES)
    resource = attributes(resource_attributes, {"session.id"})
    session_id = attrs.get("session.id") or resource.get("session.id")
    prompt_id = attrs.get("prompt_id")
    occurred_at = timestamp(record.get("timeUnixNano"))
    if not occurred_at:
        return None, "missing_timestamp"
    event_id = correlation_id(session_id, prompt_id, occurred_at)
    if not event_id:
        return None, "missing_prompt_id"

    token_fields = {
        "inputTokens": "input_token_count",
        "outputTokens": "output_token_count",
        "cachedInputTokens": "cached_content_token_count",
        "reasoningTokens": "thoughts_token_count",
    }
    usage_counts = {target: count(attrs.get(source)) for target, source in token_fields.items()}
    if not any(value is not None for value in usage_counts.values()):
        return None, "missing_token_counts"

    model = attrs.get("model")
    if not (isinstance(model, str) and len(model) <= 160
            and re.fullmatch(r"[A-Za-z0-9._:/-]+", model)):
        model = None

    status_code = count(attrs.get("status_code"))
    outcome = "UNKNOWN"
    if status_code is not None:
        outcome = "SUCCESS" if status_code < 400 else "ERROR"

    usage = {
        "occurredAt": occurred_at,
        "eventId": event_id,
        "modelId": model,
        **usage_counts,
        "durationMs": count(attrs.get("duration_ms")),
        "outcome": outcome,
    }
    return usage, None


class Store:
    def __init__(self, path):
        self.path = path
        os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
        self.lock = threading.Lock()
        with self.database() as db:
            db.execute("PRAGMA journal_mode=WAL")
            db.execute(
                "CREATE TABLE IF NOT EXISTS pending ("
                "id INTEGER PRIMARY KEY, event_id TEXT NOT NULL UNIQUE, body TEXT NOT NULL, "
                "attempts INTEGER NOT NULL DEFAULT 0, due REAL NOT NULL DEFAULT 0)")
            db.execute(
                "CREATE TABLE IF NOT EXISTS diagnostics ("
                "id INTEGER PRIMARY KEY, code TEXT NOT NULL, at REAL NOT NULL)")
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
        if code not in DIAGNOSTICS:
            raise ValueError("Unsupported diagnostic code")
        with self.lock, self.database() as db:
            db.execute("INSERT INTO diagnostics(code,at) VALUES (?,?)", (code, time.time()))
            db.execute(
                "DELETE FROM diagnostics WHERE id NOT IN "
                "(SELECT id FROM diagnostics ORDER BY id DESC LIMIT 1000)")

    def enqueue(self, usage):
        body = {"providerId": PROVIDER_ID, "sourceId": SOURCE_ID, "events": [usage]}
        with self.lock, self.database() as db:
            db.execute(
                "INSERT OR IGNORE INTO pending(event_id,body,due) VALUES (?,?,0)",
                (usage["eventId"], json.dumps(body, separators=(",", ":"))))

    def batch(self):
        with self.lock, self.database() as db:
            rows = db.execute(
                "SELECT id,body,attempts FROM pending WHERE due<=? ORDER BY id LIMIT ?",
                (time.time(), MAX_BATCH)).fetchall()
            if not rows:
                return []
            events = [json.loads(row[1])["events"][0] for row in rows]
            body = {"providerId": PROVIDER_ID, "sourceId": SOURCE_ID, "events": events}
            return [(row[0], row[2]) for row in rows], body

    def success(self, ids):
        with self.lock, self.database() as db:
            db.executemany("DELETE FROM pending WHERE id=?", [(row_id,) for row_id in ids])
            db.execute(
                "UPDATE stats SET value=? WHERE key='last_success'",
                (datetime.now(timezone.utc).isoformat(),))

    def failed(self, rows):
        with self.lock, self.database() as db:
            for row_id, attempts in rows:
                delay = min(300, 2 ** min(attempts + 1, 8))
                db.execute(
                    "UPDATE pending SET attempts=attempts+1,due=? WHERE id=?",
                    (time.time() + delay, row_id))
            db.execute("UPDATE stats SET value=CAST(value AS INTEGER)+1 "
                       "WHERE key='delivery_failures'")
            db.execute("INSERT INTO diagnostics(code,at) VALUES ('delivery_failure',?)",
                       (time.time(),))
            db.execute(
                "DELETE FROM diagnostics WHERE id NOT IN "
                "(SELECT id FROM diagnostics ORDER BY id DESC LIMIT 1000)")

    def status(self):
        with self.lock, self.database() as db:
            depth = db.execute("SELECT COUNT(*) FROM pending").fetchone()[0]
            failures = int(db.execute(
                "SELECT value FROM stats WHERE key='delivery_failures'").fetchone()[0])
            last = db.execute(
                "SELECT value FROM stats WHERE key='last_success'").fetchone()[0]
            diagnostics = db.execute(
                "SELECT code,COUNT(*) FROM diagnostics WHERE at>? GROUP BY code",
                (time.time() - 86400,)).fetchall()
            return {
                "status": "ok",
                "queueDepth": depth,
                "deliveryFailures": failures,
                "lastSuccessfulDelivery": last or None,
                "diagnosticsLast24Hours": dict(diagnostics),
            }


def send_batch(body):
    token = env("CLOUDCOST_INGESTION_TOKEN", "")
    if len(token) < 32:
        raise RuntimeError("collector token is not configured")
    request = Request(
        env("CLOUDCOST_API_BASE", "http://127.0.0.1:8080/api/v1")
        + "/ai/usage-events/batch",
        data=json.dumps(body).encode(),
        method="POST",
        headers={"Content-Type": "application/json", "Authorization": "Bearer " + token},
    )
    with urlopen(request, timeout=10) as response:
        return json.loads(response.read(64 * 1024))


def required_otlp_token():
    token = env("GEMINI_COLLECTOR_OTLP_TOKEN", "")
    if len(token) < 32:
        raise RuntimeError(
            "GEMINI_COLLECTOR_OTLP_TOKEN must be a separate random token of at least 32 characters")
    return token


class Forwarder(threading.Thread):
    def __init__(self, store):
        super().__init__(daemon=True)
        self.store = store

    def run(self):
        while True:
            if not self.deliver_once():
                time.sleep(0.5)

    def deliver_once(self):
        result = self.store.batch()
        if not result:
            return False
        rows, body = result
        try:
            ack = send_batch(body)
            if (ack.get("received") != len(body["events"]) or
                    ack.get("accepted", 0) + ack.get("duplicates", 0) != len(body["events"])):
                raise RuntimeError("backend acknowledgement did not account for the full batch")
            self.store.success([row[0] for row in rows])
        except Exception:
            self.store.failed(rows)
        return True


class Handler(BaseHTTPRequestHandler):
    store: Store
    otlp_token: str | None = None
    otlp_success = {"partialSuccess": {}}

    def log_message(self, fmt, *args):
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

    def reject_unauthorized(self):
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

    def do_POST(self):
        if self.path not in ("/v1/logs", "/v1/traces", "/v1/metrics"):
            return self.respond(404, {"error": "not found"})
        supplied_token = self.headers.get("X-CloudCost-OTLP-Token", "")
        if (not isinstance(self.otlp_token, str) or len(self.otlp_token) < 32 or
                not hmac.compare_digest(self.otlp_token, supplied_token)):
            return self.reject_unauthorized()
        try:
            length = int(self.headers.get("Content-Length", "-1"))
            if length < 0:
                return self.respond(400, {"error": "invalid OTLP JSON"})
            if length > MAX_BODY:
                return self.respond(413, {"error": "payload too large"})
            if self.path in ("/v1/traces", "/v1/metrics"):
                remaining = length
                while remaining:
                    chunk = self.rfile.read(min(65536, remaining))
                    if not chunk:
                        return self.respond(400, {"error": "invalid OTLP JSON"})
                    remaining -= len(chunk)
                return self.respond(200, self.otlp_success)

            document = json.loads(self.rfile.read(length))
            if not isinstance(document, dict):
                return self.respond(400, {"error": "invalid OTLP JSON"})
            for resource in document.get("resourceLogs", []):
                if not isinstance(resource, dict):
                    continue
                resource_attrs = attributes(
                    resource.get("resource", {}).get("attributes", []), {"session.id"})
                for scope in resource.get("scopeLogs", []):
                    if not isinstance(scope, dict):
                        continue
                    for record in scope.get("logRecords", []):
                        usage, diagnostic = normalize(record, resource_attrs)
                        if usage:
                            self.store.enqueue(usage)
                        elif diagnostic:
                            self.store.diagnostic(diagnostic)
            self.respond(200, self.otlp_success)
        except (ValueError, TypeError, KeyError, AttributeError):
            self.respond(400, {"error": "invalid OTLP JSON"})


def main():
    otlp_token = required_otlp_token()
    db_path = env("GEMINI_COLLECTOR_DB", "./data/gemini-cli-telemetry.sqlite3")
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
    server = ThreadingHTTPServer(
        (env("GEMINI_COLLECTOR_HOST", "127.0.0.1"),
         int(env("GEMINI_COLLECTOR_PORT", "4318"))),
        Handler,
    )
    server.serve_forever()


if __name__ == "__main__":
    main()
