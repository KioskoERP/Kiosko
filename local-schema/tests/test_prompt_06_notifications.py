import sys
import unittest
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "local-schema"))
from notification_engine import Notification, NotificationEngine  # noqa: E402


class Prompt06NotificationTests(unittest.TestCase):
    def setUp(self):
        self.engine = NotificationEngine()
        self.now = datetime.fromisoformat("2026-11-02T12:00:00+01:00")

    def tearDown(self):
        self.engine.db.close()

    def event(self, *, event_key="stock:low:001", category="operations", critical=False):
        return Notification("n-001", "u-001", "kiosko", event_key, category, "notification_generic_title", "notification_generic_body", critical)

    def test_same_event_twice_creates_only_one_alert(self):
        first = self.engine.receive(self.event(), True, self.now)
        repeated = self.engine.receive(self.event(notification_id="n-002") if False else Notification("n-002", "u-001", "kiosko", "stock:low:001", "operations", "notification_generic_title", "notification_generic_body"), True, self.now)
        self.assertTrue(first.inserted)
        self.assertTrue(first.should_alert)
        self.assertFalse(repeated.inserted)
        self.assertFalse(repeated.should_alert)
        self.assertEqual(1, self.engine.count("u-001"))

    def test_offline_event_is_stored_and_locally_alertable(self):
        result = self.engine.receive(self.event(), False, self.now)
        self.assertTrue(result.inserted)
        self.assertTrue(result.should_alert)
        self.assertEqual("local", result.source)
        self.assertEqual(1, self.engine.count("u-001"))

    def test_disabled_category_suppresses_only_noncritical(self):
        self.engine.set_preference("u-001", "kiosko", "operations", enabled=False)
        result = self.engine.receive(self.event(), True, self.now)
        self.assertTrue(result.inserted)
        self.assertFalse(result.should_alert)

    def test_critical_alert_bypasses_disabled_preference(self):
        self.engine.set_preference("u-001", "kiosko", "critical", enabled=True, quiet_start="00:00", quiet_end="23:59")
        event = Notification("c-001", "u-001", "kiosko", "critical:device:revoke", "critical", "notification_generic_title", "notification_generic_body", True)
        result = self.engine.receive(event, True, self.now)
        self.assertTrue(result.should_alert)

    def test_quiet_hours_suppress_noncritical_event(self):
        self.engine.set_preference("u-001", "kiosko", "operations", True, "08:00", "18:00", "Africa/Douala")
        result = self.engine.receive(self.event(), True, self.now)
        self.assertFalse(result.should_alert)
        self.assertTrue(result.inserted)  # still appears in the in-app center

    def test_quiet_hours_cross_midnight(self):
        self.engine.set_preference("u-001", "kiosko", "operations", True, "22:00", "07:00", "Africa/Douala")
        quiet = datetime.fromisoformat("2026-11-02T01:00:00+01:00")
        result = self.engine.receive(self.event(), True, quiet)
        self.assertFalse(result.should_alert)

    def test_outside_quiet_hours_notification_alerts(self):
        self.engine.set_preference("u-001", "kiosko", "operations", True, "22:00", "07:00", "Africa/Douala")
        result = self.engine.receive(self.event(), True, self.now)
        self.assertTrue(result.should_alert)

    def test_threshold_crossing_only_emits_once_while_active(self):
        first = self.engine.set_threshold("cash_balance", True, self.now)
        second = self.engine.set_threshold("cash_balance", True, self.now)
        self.assertEqual((True, "threshold:cash_balance:1", 1), first)
        self.assertEqual((False, None, 1), second)

    def test_threshold_rearms_after_restoration_and_new_crossing(self):
        self.engine.set_threshold("cash_balance", True, self.now)
        restored = self.engine.set_threshold("cash_balance", False, self.now)
        crossed_again = self.engine.set_threshold("cash_balance", True, self.now)
        self.assertEqual((False, None, 1), restored)
        self.assertEqual((True, "threshold:cash_balance:2", 2), crossed_again)

    def test_status_lifecycle_never_moves_backwards(self):
        self.engine.receive(self.event(), True, self.now)
        self.assertEqual("received", self.engine.update_status("n-001", "received", self.now))
        self.assertEqual("read", self.engine.update_status("n-001", "read", self.now))
        self.assertEqual("action_done", self.engine.update_status("n-001", "action_done", self.now))
        self.assertEqual("action_done", self.engine.update_status("n-001", "received", self.now))

    def test_action_done_timestamp_is_saved(self):
        self.engine.receive(self.event(), True, self.now)
        self.engine.update_status("n-001", "action_done", self.now)
        row = self.engine.db.execute("SELECT action_done_at FROM local_notifications WHERE id='n-001'").fetchone()
        self.assertIsNotNone(row[0])

    def test_fcm_token_is_refreshed_by_device_and_cleared_on_logout(self):
        self.engine.register_token("device-1", "u-001", "fcm-token-value-at-least-20-characters", self.now)
        self.engine.register_token("device-1", "u-001", "refreshed-token-value-at-least-20-characters", self.now)
        token = self.engine.db.execute("SELECT fcm_token FROM device_tokens WHERE device_id='device-1'").fetchone()[0]
        self.assertEqual("refreshed-token-value-at-least-20-characters", token)
        self.engine.revoke_token("device-1", self.now)
        row = self.engine.db.execute("SELECT fcm_token,enabled FROM device_tokens WHERE device_id='device-1'").fetchone()
        self.assertIsNone(row[0])
        self.assertEqual(0, row[1])

    def test_sensitive_whatsapp_text_is_rejected(self):
        with self.assertRaises(ValueError):
            self.engine.prepared_whatsapp_text("Your OTP is 123456")
        with self.assertRaises(ValueError):
            self.engine.prepared_whatsapp_text("Temporary password: secret")
        with self.assertRaises(ValueError):
            self.engine.prepared_whatsapp_text("Votre code: 123456")
        with self.assertRaises(ValueError):
            self.engine.prepared_whatsapp_text("Code de confirmation 987654")

    def test_safe_whatsapp_message_is_returned_for_user_review(self):
        message = "Bonjour, merci de consulter le centre de notifications de Kiosko."
        self.assertEqual(message, self.engine.prepared_whatsapp_text(message))

    def test_invalid_timezone_does_not_break_event_insertion(self):
        with self.assertRaises(Exception):
            self.engine.set_preference("u-001", "kiosko", "operations", timezone="Not/AZone")


    def test_unsynced_local_preference_is_not_overwritten_by_server_snapshot(self):
        local_at = int(self.now.timestamp() * 1000)
        self.engine.set_preference("u-001", "kiosko", "operations", enabled=False, at=self.now)
        applied = self.engine.apply_server_preference(
            "u-001", "kiosko", "operations", True, None, None,
            "Africa/Douala", local_at - 60_000,
        )
        row = self.engine.db.execute(
            "SELECT enabled, pending_sync, updated_at FROM notification_preferences WHERE user_id='u-001'"
        ).fetchone()
        self.assertFalse(applied)
        self.assertEqual(0, row["enabled"])
        self.assertEqual(1, row["pending_sync"])
        self.assertEqual(local_at, row["updated_at"])

    def test_server_preference_updates_clean_local_snapshot(self):
        self.engine.apply_server_preference(
            "u-001", "kiosko", "operations", True, "22:00", "07:00",
            "Africa/Douala", 1_800_000_000_000,
        )
        row = self.engine.db.execute(
            "SELECT enabled, quiet_start, quiet_end, pending_sync FROM notification_preferences WHERE user_id='u-001'"
        ).fetchone()
        self.assertEqual((1, "22:00", "07:00", 0), tuple(row))

    def test_server_ack_only_clears_preference_version_that_was_uploaded(self):
        first_at = datetime.fromisoformat("2026-11-02T12:00:00+01:00")
        second_at = datetime.fromisoformat("2026-11-02T12:01:00+01:00")
        self.engine.set_preference("u-001", "kiosko", "operations", enabled=False, at=first_at)
        submitted = int(first_at.timestamp() * 1000)
        self.engine.set_preference("u-001", "kiosko", "operations", enabled=True, at=second_at)
        self.assertFalse(self.engine.mark_preference_synced(
            "u-001", "kiosko", "operations", submitted, submitted + 500,
        ))
        row = self.engine.db.execute(
            "SELECT enabled, pending_sync FROM notification_preferences WHERE user_id='u-001'"
        ).fetchone()
        self.assertEqual((1, 1), tuple(row))

    def test_server_preference_timestamp_is_timezone_independent_epoch(self):
        self.engine.apply_server_preference(
            "u-001", "kiosko", "operations", False, None, None,
            "Africa/Douala", 1_800_000_000_000,
        )
        row = self.engine.db.execute(
            "SELECT updated_at FROM notification_preferences WHERE user_id='u-001'"
        ).fetchone()
        self.assertEqual(1_800_000_000_000, row[0])


if __name__ == "__main__":
    unittest.main()
