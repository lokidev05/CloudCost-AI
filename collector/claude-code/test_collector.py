import json
import os
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
from urllib.request import Request, urlopen
from http.server import ThreadingHTTPServer
from urllib.error import HTTPError, URLError

import collector
from collector import Forwarder, Handler, Store, deterministic_id, normalize, required_otlp_token, send_batch


def record(name="claude_code.api_request", **attrs):
    values = {"event.name": name, "event.timestamp": "2026-12-09T12:00:00Z", **attrs}
    return {"attributes": [{"key": k, "value": {"stringValue": v} if isinstance(v, str)
                            else {"intValue": v}} for k, v in values.items()]}


class CollectorTests(unittest.TestCase):
    def test_authenticated_backend_forwarding_uses_phase_one_endpoint(self):
        class Response:
            def __enter__(self):
                return self
            def __exit__(self, *args):
                return False
            def read(self, _limit):
                return b'{"received":1,"accepted":1,"duplicates":0}'

        token = "random-test-token-longer-than-32-characters"
        body = {"providerId": "anthropic", "sourceId": "claude-code-otel", "events": []}
        with patch.dict(os.environ, {"CLOUDCOST_INGESTION_TOKEN": token,
                                     "CLOUDCOST_API_BASE": "http://backend/api/v1"}), \
             patch("collector.urlopen", return_value=Response()) as post:
            ack = send_batch("usage", body)
        request = post.call_args.args[0]
        self.assertEqual("http://backend/api/v1/ai/usage-events/batch", request.full_url)
        self.assertEqual("Bearer " + token, request.headers["Authorization"])
        self.assertEqual(1, ack["accepted"])

    def test_maps_all_token_categories_cost_and_metadata_without_contents(self):
        usage, cost, metadata = normalize(record(
            model="claude-sonnet-4-6", session_id="s1", **{
                "session.id": "s1", "request_id": "req_123", "event.sequence": 7,
                "input_tokens": 100, "output_tokens": 20, "cache_read_tokens": 30,
                "cache_creation_tokens": 5, "duration_ms": 200, "cost_usd_micros": 140,
                "prompt": "must not be recorded", "response": "must not be recorded"}))
        self.assertEqual(100, usage["inputTokens"])
        self.assertEqual(20, usage["outputTokens"])
        self.assertEqual(30, usage["cachedInputTokens"])
        self.assertEqual(5, usage["cacheCreationTokens"])
        self.assertIsNone(usage["reasoningTokens"])
        self.assertEqual(0.00014, cost["amount"])
        self.assertEqual("ESTIMATED", cost["kind"])
        self.assertIn("requestId", metadata)
        self.assertNotIn("prompt", json.dumps((usage, cost, metadata)))

    def test_identity_precedence_and_unstable_identity_rejection(self):
        first = deterministic_id("session", "req-a", "client-a", 1)
        self.assertEqual(first, deterministic_id("session", "req-a", "different", 99))
        self.assertNotEqual(first, deterministic_id("session", "req-b", None, 1))
        self.assertEqual(deterministic_id("session", None, None, 5),
                         deterministic_id("session", None, None, 5))
        self.assertIsNone(deterministic_id(None, None, None, None))
        usage, _, reason = normalize(record(model="model-x", input_tokens=1))
        self.assertIsNone(usage)
        self.assertEqual("missing_stable_identity", reason)

    def test_event_filtering_discards_unrelated_events(self):
        self.assertEqual((None, None, None), normalize(record("claude_code.user_prompt", prompt="private")))

    def test_optional_attributes_and_api_error(self):
        usage, cost, _ = normalize(record(session_id="s",
                                         **{"session.id": "s", "event.sequence": 1,
                                            "output_tokens": 3}))
        self.assertIsNone(cost)
        self.assertIsNone(usage["durationMs"])
        self.assertIsNone(usage["modelId"])
        modeled, _, _ = normalize(record(model="claude-sonnet-4-6", **{
            "session.id": "s", "request_id": "req-model", "output_tokens": 3}))
        self.assertEqual("claude-sonnet-4-6", modeled["modelId"])
        failed = normalize(record("claude_code.api_error", error="private details"))
        self.assertIsNone(failed[0])
        self.assertEqual("api_error", failed[2])

    def test_durable_queue_recovers_and_deduplicates_usage_and_cost(self):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "queue.sqlite3")
            usage, cost, meta = normalize(record(model="model-x", **{
                "session.id": "s", "request_id": "req", "input_tokens": 2,
                "cost_usd": 0.01}))
            store = Store(path)
            store.enqueue(usage, cost, meta)
            store.enqueue(usage, cost, meta)
            del store
            recovered = Store(path)
            usage_batch = recovered.batch("usage")
            cost_batch = recovered.batch("cost")
            self.assertEqual(1, len(usage_batch[0]))
            self.assertEqual(1, len(cost_batch[0]))
            self.assertEqual(usage["eventId"], usage_batch[1]["events"][0]["eventId"])
            recovered.failed(usage_batch[0], [0])
            # Usage and estimated cost have separate delivery rows and idempotency keys.
            self.assertEqual(2, recovered.status()["queueDepth"])
            with recovered.database() as db:
                pending = dict(db.execute("SELECT kind,attempts FROM pending"))
                usage_due = db.execute("SELECT due FROM pending WHERE kind='usage'").fetchone()[0]
                cost_due = db.execute("SELECT due FROM pending WHERE kind='cost'").fetchone()[0]
            self.assertEqual({"usage": 1, "cost": 0}, pending)
            self.assertGreater(usage_due, time.time())
            self.assertLessEqual(cost_due, time.time())

    def test_forwarder_removes_only_after_successful_duplicate_ack(self):
        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            usage, cost, meta = normalize(record(**{
                "session.id": "s", "request_id": "r", "input_tokens": 1}))
            store.enqueue(usage, cost, meta)
            with patch("collector.send_batch", return_value={
                    "received": 1, "accepted": 0, "duplicates": 1}):
                self.assertTrue(Forwarder(store).deliver_once("usage"))
            self.assertEqual(0, store.status()["queueDepth"])
            self.assertIsNotNone(store.status()["lastSuccessfulDelivery"])

    def test_forwarder_retains_rows_after_failed_delivery(self):
        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            usage, cost, meta = normalize(record(**{
                "session.id": "s", "request_id": "r", "input_tokens": 1}))
            store.enqueue(usage, cost, meta)
            with patch("collector.send_batch", side_effect=URLError("unavailable")):
                self.assertTrue(Forwarder(store).deliver_once("usage"))
            status = store.status()
            self.assertEqual(1, status["queueDepth"])
            self.assertEqual(1, status["deliveryFailures"])

    def test_otlp_json_receiver_filters_persists_and_exposes_health(self):
        with tempfile.TemporaryDirectory() as folder:
            store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.store = store
            Handler.otlp_token = "claude-ingress-test-token-longer-than-32-chars"
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                def log(name, **attrs):
                    values = {"event.name": name, **attrs}
                    return {"attributes": [
                        {"key": k, "value": {"stringValue": v} if isinstance(v, str) else {"intValue": v}}
                        for k, v in values.items()]}
                document = {"resourceLogs": [{"scopeLogs": [{"logRecords": [
                    log("claude_code.api_request", **{"event.timestamp": "2026-12-09T12:00:00Z",
                         "session.id": "s", "request_id": "req", "model": "claude-sonnet-4-6",
                         "input_tokens": 10, "prompt": "private prompt"}),
                    log("claude_code.api_error", error="private error text"),
                    log("claude_code.user_prompt", prompt="private prompt")]}]}]}
                request = Request(f"http://127.0.0.1:{server.server_port}/v1/logs",
                                  data=json.dumps(document).encode(), method="POST",
                                  headers={"Content-Type": "application/json",
                                           "X-CloudCost-OTLP-Token": Handler.otlp_token})
                with urlopen(request, timeout=3) as response:
                    ack = json.loads(response.read())
                health_request = Request(f"http://127.0.0.1:{server.server_port}/healthz")
                with urlopen(health_request, timeout=3) as response:
                    health = json.loads(response.read())
                self.assertEqual(1, ack["acceptedUsageEvents"])
                self.assertEqual(1, health["queueDepth"])
                self.assertEqual({"api_error": 1}, health["diagnosticsLast24Hours"])
                with store.database() as db:
                    queued = db.execute("SELECT body FROM pending WHERE kind='usage'").fetchone()[0]
                self.assertNotIn("private prompt", queued)
                self.assertNotIn("private error text", queued)
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)

    def test_collector_requires_a_separate_minimum_length_ingress_token(self):
        with patch.dict(os.environ, {"CLAUDE_COLLECTOR_OTLP_TOKEN": ""}):
            with self.assertRaises(RuntimeError):
                required_otlp_token()
        with patch.dict(os.environ, {"CLAUDE_COLLECTOR_OTLP_TOKEN": "short"}):
            with self.assertRaises(RuntimeError):
                required_otlp_token()
        token = "claude-ingress-test-token-longer-than-32-chars"
        with patch.dict(os.environ, {"CLAUDE_COLLECTOR_OTLP_TOKEN": token}):
            self.assertEqual(token, required_otlp_token())

    def test_receiver_rejects_missing_and_wrong_ingress_auth_before_queueing(self):
        with tempfile.TemporaryDirectory() as folder:
            Handler.store = Store(os.path.join(folder, "queue.sqlite3"))
            Handler.otlp_token = "claude-ingress-test-token-longer-than-32-chars"
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                for headers in ({}, {"X-CloudCost-OTLP-Token": "incorrect"}):
                    request = Request(
                        f"http://127.0.0.1:{server.server_port}/v1/logs",
                        data=b"malformed-private-content", method="POST", headers=headers)
                    with self.assertRaises(HTTPError) as raised:
                        urlopen(request, timeout=3)
                    self.assertEqual(401, raised.exception.code)
                self.assertEqual(0, Handler.store.status()["queueDepth"])
            finally:
                server.shutdown()
                server.server_close()
                thread.join(timeout=3)

    def test_invalid_or_missing_tokens_do_not_create_usage(self):
        usage, _, reason = normalize(record(model="x", **{"session.id": "s", "request_id": "r"}))
        self.assertIsNone(usage)
        self.assertEqual("missing_token_counts", reason)


if __name__ == "__main__":
    unittest.main()
