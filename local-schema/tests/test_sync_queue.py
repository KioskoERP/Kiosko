"""Local SQLite contract tests for the Prompt 0.2 sync_queue schema."""
from pathlib import Path
import sqlite3
import unittest

SCHEMA = Path(__file__).resolve().parents[1] / "sync_queue.sql"
VALID_APP = "kiosko"


class SyncQueueSchemaTests(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.db.executescript(SCHEMA.read_text(encoding="utf-8"))

    def tearDown(self):
        self.db.close()

    def insert(self, **overrides):
        row = {
            "operation_id": "00000000-0000-4000-8000-000000000001",
            "organization_id": "org-1",
            "device_id": "device-1",
            "app_key": VALID_APP,
            "entity_type": "sale",
            "entity_local_id": "local-sale-1",
            "entity_key": "sale:local-sale-1",
            "operation_type": "insert",
            "payload_json": '{"amount_xaf":45000}',
            "created_at_device": "2026-11-01T10:00:00Z",
        }
        row.update(overrides)
        keys = ",".join(row)
        marks = ",".join("?" for _ in row)
        self.db.execute(f"INSERT INTO sync_queue ({keys}) VALUES ({marks})", tuple(row.values()))

    def test_insert_defaults_pending_and_attempts_zero(self):
        self.insert()
        status, attempts = self.db.execute("SELECT status, attempts FROM sync_queue").fetchone()
        self.assertEqual((status, attempts), ("pending", 0))

    def test_operation_id_is_idempotency_primary_key(self):
        self.insert()
        with self.assertRaises(sqlite3.IntegrityError):
            self.insert()

    def test_rejects_unknown_app(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.insert(app_key="unknown_app")

    def test_rejects_unknown_operation(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.insert(operation_type="upsert")

    def test_rejects_unknown_state(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.insert(status="done")

    def test_rejects_negative_attempts(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.insert(attempts=-1)

    def test_retry_can_be_scheduled_and_completed(self):
        self.insert()
        self.db.execute(
            "UPDATE sync_queue SET status='retry', attempts=1, next_attempt_at=? WHERE operation_id=?",
            ("2026-11-01T10:01:00Z", "00000000-0000-4000-8000-000000000001"),
        )
        self.db.execute(
            "UPDATE sync_queue SET status='succeeded', server_record_id=?, completed_at=? WHERE operation_id=?",
            ("server-1", "2026-11-01T10:02:00Z", "00000000-0000-4000-8000-000000000001"),
        )
        row = self.db.execute(
            "SELECT status, server_record_id, completed_at FROM sync_queue"
        ).fetchone()
        self.assertEqual(row, ("succeeded", "server-1", "2026-11-01T10:02:00Z"))

    def test_required_indexes_exist(self):
        indexes = {r[0] for r in self.db.execute("SELECT name FROM sqlite_master WHERE type='index'")}
        self.assertTrue({"sync_queue_ready_idx", "sync_queue_entity_idx", "sync_queue_org_app_idx"}.issubset(indexes))


if __name__ == "__main__":
    unittest.main()
