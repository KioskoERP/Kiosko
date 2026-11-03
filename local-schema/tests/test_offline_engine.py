import os
import sqlite3
import sys
import unittest
from datetime import datetime, timezone

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from offline_engine import LocalOutbox, Operation, ServerClockGuard, SyncServer


class OfflineEngineTests(unittest.TestCase):
    def setUp(self):
        self.local_db = sqlite3.connect(":memory:")
        self.server_db = sqlite3.connect(":memory:")
        self.outbox = LocalOutbox(self.local_db)
        self.server = SyncServer(self.server_db)
        self.base = dict(organization_id="org-1", outlet_id="outlet-1", device_id="device-1",
                         app_key="kiosko", entity_type="sale", entity_id="sale-1", entity_key="sale-1")

    def tearDown(self):
        self.local_db.close()
        self.server_db.close()

    def op(self, **overrides):
        values = {**self.base, "operation_type": "insert", "payload": {"amount_xaf": 2500}}
        values.update(overrides)
        return Operation.create(**values)

    def test_duplicate_local_event_is_enqueued_once(self):
        op = self.op(operation_id="op-1")
        self.assertTrue(self.outbox.enqueue(op))
        self.assertFalse(self.outbox.enqueue(op))
        count = self.local_db.execute("SELECT count(*) FROM sync_queue").fetchone()[0]
        self.assertEqual(count, 1)

    def test_disconnect_and_retry_after_server_commit_has_no_duplicate(self):
        op = self.op(operation_id="op-2")
        self.outbox.enqueue(op)
        first = self.server.apply(op, "2026-11-02T10:00:00+00:00")
        # Simulate network loss before the device receives its acknowledgement.
        replay = self.server.apply(op, "2026-11-02T10:05:00+00:00")
        self.assertEqual(first, replay)
        self.assertEqual(self.server_db.execute("SELECT count(*) FROM records").fetchone()[0], 1)
        self.assertEqual(self.server_db.execute("SELECT count(*) FROM receipts").fetchone()[0], 1)

    def test_first_server_insert_wins_and_later_duplicate_is_flagged(self):
        first = self.op(operation_id="op-a", payload={"amount_xaf": 1000})
        later = self.op(operation_id="op-b", entity_id="sale-2", payload={"amount_xaf": 1200})
        accepted = self.server.apply(first, "2026-11-02T10:00:00+00:00")
        conflict = self.server.apply(later, "2026-11-02T10:01:00+00:00")
        self.assertEqual(accepted["outcome"], "accepted")
        self.assertEqual(conflict["outcome"], "conflict")
        self.assertEqual(conflict["error_code"], "SERVER_RECORD_WINS")
        self.assertEqual(self.server_db.execute("SELECT count(*) FROM records").fetchone()[0], 1)

    def test_stale_update_does_not_overwrite_first_server_update(self):
        self.server.apply(self.op(operation_id="op-c"), "2026-11-02T10:00:00+00:00")
        update_a = self.op(operation_id="op-d", operation_type="update", base_server_version=1,
                           payload={"amount_xaf": 3000})
        update_b = self.op(operation_id="op-e", operation_type="update", base_server_version=1,
                           payload={"amount_xaf": 4000})
        self.assertEqual(self.server.apply(update_a)["outcome"], "accepted")
        result = self.server.apply(update_b)
        self.assertEqual(result["outcome"], "conflict")
        self.assertEqual(result["error_code"], "STALE_BASE_VERSION")
        row = self.server_db.execute("SELECT payload_json,version FROM records").fetchone()
        self.assertEqual(row[0], '{"amount_xaf":3000}')
        self.assertEqual(row[1], 2)

    def test_immutable_sms_source_is_not_modified_but_correction_is_appended(self):
        source = self.op(operation_id="op-f", immutable=True, payload={"amount_xaf": 5000})
        self.server.apply(source)
        forbidden_update = self.op(operation_id="op-g", operation_type="update", base_server_version=1,
                                   payload={"amount_xaf": 4500})
        self.assertEqual(self.server.apply(forbidden_update)["error_code"], "IMMUTABLE_SOURCE_RECORD")
        correction = self.op(operation_id="op-h", entity_id="correction-1", entity_key="correction-1",
                             operation_type="append_correction", correction_of="sale-1",
                             correction_reason="Montant confirmé sur le reçu", payload={"amount_xaf": -500})
        self.assertEqual(self.server.apply(correction)["outcome"], "accepted")
        self.assertEqual(self.server_db.execute("SELECT count(*) FROM records").fetchone()[0], 2)
        source_row = self.server_db.execute("SELECT payload_json FROM records WHERE id='sale-1'").fetchone()
        self.assertEqual(source_row[0], '{"amount_xaf":5000}')
        correction_row = self.server_db.execute("SELECT payload_json,correction_reason FROM records WHERE id='correction-1'").fetchone()
        self.assertEqual(correction_row[0], '{"before":{"amount_xaf":5000},"after":{"amount_xaf":-500}}')
        self.assertEqual(correction_row[1], "Montant confirmé sur le reçu")

    def test_correction_without_reason_and_sensitive_payload_are_rejected(self):
        correction = self.op(operation_id="op-i", operation_type="append_correction", correction_of="sale-1",
                             correction_reason=" ")
        with self.assertRaises(ValueError):
            self.outbox.enqueue(correction)
        unsafe = self.op(operation_id="op-j", payload={"raw_sms": "private"})
        with self.assertRaises(ValueError):
            self.outbox.enqueue(unsafe)


    def test_sms_entity_type_is_immutable_even_without_client_flag(self):
        sms = self.op(operation_id="op-sms", entity_type="sms_transaction", immutable=False)
        self.assertEqual(self.server.apply(sms)["outcome"], "accepted")
        update = self.op(operation_id="op-sms-update", entity_type="sms_transaction",
                         operation_type="update", base_server_version=1)
        self.assertEqual(self.server.apply(update)["error_code"], "IMMUTABLE_SOURCE_RECORD")

    def test_organization_level_unique_key_is_enforced_when_outlet_is_null(self):
        first = self.op(operation_id="op-org-a", outlet_id=None, entity_type="client", entity_id="client-a", entity_key="client-unique")
        second = self.op(operation_id="op-org-b", outlet_id=None, entity_type="client", entity_id="client-b", entity_key="client-unique")
        self.assertEqual(self.server.apply(first)["outcome"], "accepted")
        self.assertEqual(self.server.apply(second)["outcome"], "conflict")

    def test_offline_data_remains_present_after_grace_restriction(self):
        op = self.op(operation_id="op-local-preserved")
        self.outbox.enqueue(op)
        expired = ServerClockGuard.evaluate("Pro", 1_000_000, 100,
                                            1_000_000 + 8 * 86_400_000, 100 + 8 * 86_400_000)
        self.assertEqual(expired.state, "RESTRICTED_CAPTURE_ONLY")
        self.assertEqual(self.local_db.execute("SELECT count(*) FROM sync_queue").fetchone()[0], 1)

    def test_batch_is_capped_at_fifty_and_leased(self):
        for n in range(51):
            self.outbox.enqueue(self.op(operation_id=f"batch-{n}", entity_id=f"sale-{n}", entity_key=f"sale-{n}"))
        rows = self.outbox.claim_batch("2026-11-02T10:00:00+00:00", "2026-11-02T10:05:00+00:00", 50)
        self.assertEqual(len(rows), 50)
        self.assertEqual(self.local_db.execute("SELECT count(*) FROM sync_queue WHERE status='processing'").fetchone()[0], 50)
        with self.assertRaises(ValueError):
            self.outbox.claim_batch("now", "later", 51)

    def test_clock_rollback_is_detected_during_same_boot(self):
        result = ServerClockGuard.evaluate("Pro", server_time_ms=1_000_000,
                                           last_elapsed_ms=500_000, current_wall_ms=800_000,
                                           current_elapsed_ms=700_000)
        self.assertEqual(result.state, "CLOCK_ROLLBACK")

    def test_clock_rollback_after_reboot_is_detected(self):
        result = ServerClockGuard.evaluate("Réseau", server_time_ms=10_000_000,
                                           last_elapsed_ms=9_000_000, current_wall_ms=9_000_000,
                                           current_elapsed_ms=100, last_wall_ms=10_100_000)
        self.assertEqual(result.state, "CLOCK_ROLLBACK")

    def test_tier_grace_windows_and_warning_states(self):
        day = 24 * 60 * 60 * 1000
        base = 1_700_000_000_000
        early = ServerClockGuard.evaluate("Essentiel", base, 100, base + 3 * day, 100 + 3 * day)
        warn = ServerClockGuard.evaluate("Pro", base, 100, base + 4 * day, 100 + 4 * day)
        expired = ServerClockGuard.evaluate("Réseau", base, 100, base + 15 * day, 100 + 15 * day)
        self.assertEqual(early.state, "ACTIVE_BADGE")
        self.assertEqual(warn.state, "CONNECT_BEFORE_DATE")
        self.assertEqual(warn.grace_days, 7)
        self.assertEqual(expired.state, "RESTRICTED_CAPTURE_ONLY")
        self.assertEqual(expired.grace_days, 14)


if __name__ == "__main__":
    unittest.main(verbosity=2)
