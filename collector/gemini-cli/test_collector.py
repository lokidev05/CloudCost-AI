import json
import os
import tempfile
import threading
import time
import uuid
import unittest
from datetime import datetime, timezone
from http.server import ThreadingHTTPServer
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from unittest.mock import patch

import collector
from collector import Forwarder, Handler, Store, normalize, required_otlp_token, send_batch

OTLP_TOKEN = "separate-otlp-ingress-test-token-over-32-chars"


def otlp_value(value):
    if isinstance(value, bool):
        return {"boolValue": value}
    if isinstance(value, int):
        return {"intValue": str(value)}
    return {"stringValue": value}


def log_record(name="gemini_cli.api_response", timestamp_ns=None, **attrs):
    instant = timestamp_ns or int(datetime(
        2026, 12, 9, 12, tzinfo=timezone.utc).timestamp() * 1_000_000_000)
    return {
        "timeUnixNano": str(instant),
        "attributes": [
            {"key": "event.name", "value": otlp_value(name)},
            *({"key": key, "value": otlp_value(value)} for key, value in attrs.items()),
        ],
    }


class CollectorTests(unittest.TestCase):
    def test_normalizes_documented_response_usage_and_keeps_optional_values_null(self):
        usage, diagnostic = normalize(log_record(
            model="gemini-2.5-pro", prompt_id="synthetic-prompt-001", **{
                "session.id": "synthetic-session",
                "status_code": 200,
                "duration_ms": 325,
                "input_token_count": 120,
                "output_token_count": 42,
                "cached_content_token_count": 18,
                "thoughts_token_count": 7,
                "tool_token_count": 99,
                "total_token_count": 187,
            }))
        self.assertIsNone(diagnostic)
        self.assertEqual("gemini-2.5-pro", usage["modelId"])
        self.assertEqual(120, usage["inputTokens"])
        self.assertEqual(42, usage["outputTokens"])
        self.assertEqual(18, usage["cachedInputTokens"])
        self.assertEqual(7, usage["reasoningTokens"])
        self.assertIsNone(usage.get("cacheCreationTokens"))
        self.assertEqual(325, usage["durationMs"])
        self.assertEqual("SUCCESS", usage["outcome"])
        self.assertEqual(5, uuid.UUID(usage["eventId"]).version)

    def test_only_api_response_is_normalized_and_content_is_not_retained(self):
        request = log_record(
            "gemini_cli.api_request", prompt_id="prompt-secret",
            request_text="private prompt", model="model-x")
        tool = log_record(
            "gemini_cli.tool_call", function_args="private tool arguments")
        self.assertEqual((None, None), normalize(request))
        self.assertEqual((None, None), normalize(tool))

        usage, _ = normalize(log_record(
            prompt_id="prompt-secret", **{"session.id": "session-secret"},
            model="model-x", input_token_count=1,
            request_text="private prompt", response_text="private response",
            api_key="private credential"))
        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            store.enqueue(usage)
            with store.database() as db:
                body = db.execute("SELECT body FROM pending").fetchone()[0]
            for value in ("prompt-secret", "session-secret", "private prompt",
                          "private response", "private tool arguments", "private credential"):
                self.assertNotIn(value, body)

    def test_event_id_is_deterministic_from_correlation_and_timestamp_only(self):
        record = log_record(prompt_id="correlation-1", **{"session.id": "session-1",
                             "input_token_count": 1})
        first, _ = normalize(record)
        replay, _ = normalize(record)
        changed, _ = normalize(log_record(
            prompt_id="correlation-2", **{"session.id": "session-1",
                                          "input_token_count": 1}))
        self.assertEqual(first["eventId"], replay["eventId"])
        self.assertNotEqual(first["eventId"], changed["eventId"])

    def test_timestamp_correlation_and_token_counts_are_not_invented(self):
        missing_time = log_record(prompt_id="p", input_token_count=1)
        del missing_time["timeUnixNano"]
        self.assertEqual((None, "missing_timestamp"), normalize(missing_time))
        self.assertEqual((None, "missing_prompt_id"), normalize(
            log_record(input_token_count=1)))
        self.assertEqual((None, "missing_token_counts"), normalize(
            log_record(prompt_id="p", total_token_count=5)))

        usage, _ = normalize(log_record(
            prompt_id="p", input_token_count=-1,
            output_token_count=0, status_code=200))
        self.assertIsNone(usage["inputTokens"])
        self.assertEqual(0, usage["outputTokens"])
        self.assertEqual("SUCCESS", usage["outcome"])

    def test_status_and_invalid_optional_attributes_are_handled_without_defaults(self):
        usage, _ = normalize(log_record(
            prompt_id="p", model="invalid model text", input_token_count=3,
            status_code=503, duration_ms=-1))
        self.assertIsNone(usage["modelId"])
        self.assertIsNone(usage["durationMs"])
        self.assertEqual("ERROR", usage["outcome"])

        unknown, _ = normalize(log_record(prompt_id="p", output_token_count=1))
        self.assertEqual("UNKNOWN", unknown["outcome"])

    def test_queue_is_durable_and_duplicate_safe(self):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "queue.sqlite3")
            usage, _ = normalize(log_record(prompt_id="p", input_token_count=2))
            first = Store(path)
            first.enqueue(usage)
            first.enqueue(usage)
            del first
            reopened = Store(path)
            rows, body = reopened.batch()
            self.assertEqual(1, len(rows))
            self.assertEqual(usage["eventId"], body["events"][0]["eventId"])
            self.assertEqual("gemini-cli-otel", body["sourceId"])

    def test_forwarder_acknowledges_backend_duplicates_and_retries_failures(self):
        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            usage, _ = normalize(log_record(prompt_id="p", input_token_count=1))
            store.enqueue(usage)
            with patch("collector.send_batch", return_value={
                    "received": 1, "accepted": 0, "duplicates": 1}):
                self.assertTrue(Forwarder(store).deliver_once())
            self.assertEqual(0, store.status()["queueDepth"])
            self.assertIsNotNone(store.status()["lastSuccessfulDelivery"])

            store.enqueue(usage)
            with patch("collector.send_batch", side_effect=URLError("private transport detail")):
                self.assertTrue(Forwarder(store).deliver_once())
            status = store.status()
            self.assertEqual(1, status["queueDepth"])
            self.assertEqual(1, status["deliveryFailures"])
            self.assertEqual({"delivery_failure": 1}, status["diagnosticsLast24Hours"])
            with store.database() as db:
                attempts, due = db.execute(
                    "SELECT attempts,due FROM pending").fetchone()
            self.assertEqual(1, attempts)
            self.assertGreater(due, time.time())

    def test_backend_forwarding_uses_authenticated_usage_endpoint(self):
        class Response:
            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def read(self, _limit):
                return b'{"received":1,"accepted":1,"duplicates":0}'

        token = "synthetic-test-token-longer-than-32-characters"
        body = {"providerId": "google", "sourceId": "gemini-cli-otel", "events": []}
        with patch.dict(os.environ, {
                "CLOUDCOST_INGESTION_TOKEN": token,
                "CLOUDCOST_API_BASE": "http://backend/api/v1"}), \
                patch("collector.urlopen", return_value=Response()) as post:
            ack = send_batch(body)
        request = post.call_args.args[0]
        self.assertEqual(
            "http://backend/api/v1/ai/usage-events/batch", request.full_url)
        self.assertEqual("Bearer " + token, request.headers["Authorization"])
        self.assertEqual(1, ack["accepted"])

    def test_collector_requires_a_separate_minimum_length_ingress_token(self):
        with patch.dict(os.environ, {"GEMINI_COLLECTOR_OTLP_TOKEN": ""}):
            with self.assertRaises(RuntimeError):
                required_otlp_token()
        with patch.dict(os.environ, {"GEMINI_COLLECTOR_OTLP_TOKEN": "short"}):
            with self.assertRaises(RuntimeError):
                required_otlp_token()
        with patch.dict(os.environ, {"GEMINI_COLLECTOR_OTLP_TOKEN": OTLP_TOKEN}):
            self.assertEqual(OTLP_TOKEN, required_otlp_token())

    def test_otlp_receiver_filters_events_persists_only_allowlisted_data(self):
        logged_messages = []

        def capture_log(_handler, fmt, *args):
            logged_messages.append(fmt % args)

        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.store = store
            Handler.otlp_token = OTLP_TOKEN
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                data = {
                    "resourceLogs": [{
                        "resource": {"attributes": [
                            {"key": "session.id", "value": otlp_value("session-private")},
                            {"key": "user.email", "value": otlp_value("private@example.test")},
                        ]},
                        "scopeLogs": [{
                            "logRecords": [
                                log_record(prompt_id="prompt-private", model="gemini-2.5-flash",
                                           input_token_count=10, output_token_count=2,
                                           request_text="private prompt",
                                           response_text="private response"),
                                log_record("gemini_cli.api_request", prompt_id="request-private",
                                           request_text="another private prompt"),
                                log_record("gemini_cli.tool_call",
                                           function_args="private tool arguments"),
                            ],
                        }],
                    }],
                }
                request = Request(
                    f"http://127.0.0.1:{server.server_port}/v1/logs",
                    data=json.dumps(data).encode(), method="POST",
                    headers={"Content-Type": "application/json",
                             "X-CloudCost-OTLP-Token": OTLP_TOKEN})
                with patch.object(
                        Handler, "log_message", autospec=True, side_effect=capture_log):
                    with urlopen(request, timeout=3) as response:
                        ack = json.loads(response.read())
                    with urlopen(
                            f"http://127.0.0.1:{server.server_port}/healthz",
                            timeout=3) as response:
                        health = json.loads(response.read())
                self.assertEqual({"partialSuccess": {}}, ack)
                self.assertEqual(1, health["queueDepth"])
                self.assertNotIn("private", repr(logged_messages))
                with store.database() as db:
                    queued = db.execute("SELECT body FROM pending").fetchone()[0]
                for private_value in (
                        "prompt-private", "session-private", "private@example.test",
                        "private prompt", "private response", "tool arguments"):
                    self.assertNotIn(private_value, queued)
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)

    def test_all_otlp_signals_reject_missing_or_wrong_auth_before_reading_body(self):
        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.store = store
            Handler.otlp_token = OTLP_TOKEN
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                for signal in ("logs", "traces", "metrics"):
                    url = f"http://127.0.0.1:{server.server_port}/v1/{signal}"
                    for headers in ({}, {"X-CloudCost-OTLP-Token": "incorrect"}):
                        request = Request(
                            url, data=b"malformed-private-content",
                            method="POST", headers=headers)
                        with self.assertRaises(HTTPError) as raised:
                            urlopen(request, timeout=3)
                        self.assertEqual(401, raised.exception.code)
                self.assertEqual(0, store.status()["queueDepth"])
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)

    def test_missing_handler_ingress_token_fails_closed(self):
        with tempfile.TemporaryDirectory() as folder:
            Handler.store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.otlp_token = None
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                for signal in ("logs", "traces", "metrics"):
                    request = Request(
                        f"http://127.0.0.1:{server.server_port}/v1/{signal}",
                        data=b"{}", method="POST",
                        headers={"X-CloudCost-OTLP-Token": OTLP_TOKEN})
                    with self.assertRaises(HTTPError) as raised:
                        urlopen(request, timeout=3)
                    self.assertEqual(401, raised.exception.code)
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)

    def test_authenticated_traces_and_metrics_return_success_without_retaining_content(self):
        private_value = "trace-metric-private-content-marker"
        logged_messages = []

        def capture_log(_handler, fmt, *args):
            logged_messages.append(fmt % args)

        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.store = store
            Handler.otlp_token = OTLP_TOKEN
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                with patch.object(
                        Handler, "log_message", autospec=True, side_effect=capture_log), \
                        patch.object(store, "enqueue", wraps=store.enqueue) as enqueue:
                    for signal, body in (
                        ("traces", {"resourceSpans": [{"private": private_value}]}),
                        ("metrics", {"resourceMetrics": [{"private": private_value}]}),
                    ):
                        request = Request(
                            f"http://127.0.0.1:{server.server_port}/v1/{signal}",
                            data=json.dumps(body).encode(), method="POST",
                            headers={"Content-Type": "application/json",
                                     "X-CloudCost-OTLP-Token": OTLP_TOKEN})
                        with urlopen(request, timeout=3) as response:
                            self.assertEqual(200, response.status)
                            self.assertEqual(
                                {"partialSuccess": {}}, json.loads(response.read()))
                    enqueue.assert_not_called()

                self.assertEqual(0, store.status()["queueDepth"])
                self.assertNotIn(private_value, repr(logged_messages))
                with store.database() as db:
                    self.assertEqual(0, db.execute("SELECT COUNT(*) FROM pending").fetchone()[0])
                    self.assertEqual(
                        0, db.execute("SELECT COUNT(*) FROM diagnostics").fetchone()[0])
                    stored_values = db.execute(
                        "SELECT name,sql FROM sqlite_master").fetchall()
                self.assertNotIn(private_value, repr(stored_values))
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)

    def test_receiver_rejects_oversized_payload_before_reading_body(self):
        with tempfile.TemporaryDirectory() as folder:
            Handler.store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.otlp_token = OTLP_TOKEN
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                request = Request(
                    f"http://127.0.0.1:{server.server_port}/v1/logs",
                    data=b"x", method="POST",
                    headers={"X-CloudCost-OTLP-Token": OTLP_TOKEN})
                request.add_header("Content-Length", str(collector.MAX_BODY + 1))
                with self.assertRaises(HTTPError) as raised:
                    urlopen(request, timeout=3)
                self.assertEqual(413, raised.exception.code)
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)


if __name__ == "__main__":
    unittest.main()
