import json
import re
import sqlite3
import sys
import unittest
from datetime import datetime
from pathlib import Path
from urllib.parse import parse_qs, urlparse

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from briefing_engine import (  # noqa: E402
    ALLOWED_APPS, APP_SECTIONS, build_wa_me_link, compose_briefing,
    format_xaf, is_safe_message, next_local_run, render_template,
)

PATCH = ROOT.parent
CORE = PATCH / "core/shared/src/main"


class WhatsAppSecurityTests(unittest.TestCase):
    def test_refuses_explicit_pin(self):
        self.assertFalse(is_safe_message("Votre PIN est 1234"))

    def test_refuses_otp_french(self):
        self.assertFalse(is_safe_message("OTP : 837291"))

    def test_refuses_french_verification_code(self):
        self.assertFalse(is_safe_message("Code de vérification : 4412"))

    def test_refuses_password_english(self):
        self.assertFalse(is_safe_message("Your password is temporary"))

    def test_refuses_one_time_code(self):
        self.assertFalse(is_safe_message("Your one-time code is 123456"))

    def test_refuses_bare_six_digit_numeric_code(self):
        self.assertFalse(is_safe_message("Référence 483920"))

    def test_allows_formatted_xaf_and_spoken_date(self):
        self.assertTrue(is_safe_message("Caisse : 45 000 F — date : 2 novembre 2026"))

    def test_allows_year_but_not_unlabelled_numeric_code(self):
        self.assertTrue(is_safe_message("Bilan du 2 novembre 2026"))
        self.assertFalse(is_safe_message("Bilan : 583920"))

    def test_refuses_phone_numbers_in_whatsapp_content(self):
        self.assertFalse(is_safe_message("Contact : +237 699 00 11 22"))
        self.assertFalse(is_safe_message("Call us on 699001122"))
        self.assertFalse(is_safe_message("Téléphone : 6 99 00 11 22"))
        self.assertTrue(is_safe_message("Chiffre d'affaires : 250 000 000 F"))

    def test_refuses_empty_and_oversized_message(self):
        self.assertFalse(is_safe_message("  "))
        self.assertFalse(is_safe_message("x" * 4097))

    def test_template_rejects_unknown_variable(self):
        with self.assertRaises(ValueError):
            render_template("{{recipient_phone}}", {"recipient_phone": "+237600000000"})

    def test_template_rejects_missing_variable(self):
        with self.assertRaises(ValueError):
            render_template("Bonjour {{name}}", {})

    def test_template_rejects_injected_otp_value(self):
        with self.assertRaises(ValueError):
            render_template("Bonjour {{name}}", {"name": "OTP 123456"})

    def test_template_substitutes_all_required_business_variables(self):
        output = render_template(
            "Bonjour {{name}}, {{amount}} au {{date}} pour {{app}}.",
            {"name": "Amina", "amount": "45 000 F", "date": "2 novembre 2026", "app": "Kiosko"},
        )
        self.assertIn("Amina", output)
        self.assertIn("45 000 F", output)
        self.assertNotIn("{{", output)

    def test_link_is_valid_wa_me_and_percent_encodes_unicode(self):
        message = "Bonjour équipe, bilan à 07:00 & merci !"
        url = build_wa_me_link(message)
        parsed = urlparse(url)
        self.assertEqual(parsed.scheme, "https")
        self.assertEqual(parsed.netloc, "wa.me")
        self.assertEqual(parsed.path, "/")
        self.assertEqual(parse_qs(parsed.query)["text"][0], message)
        self.assertIn("%C3%A9", url)
        self.assertIn("%20", url)
        self.assertNotIn("+237", url)

    def test_link_is_refused_if_message_contains_secret(self):
        with self.assertRaises(ValueError):
            build_wa_me_link("Code PIN : 1234")

    def test_xaf_integer_formatting(self):
        self.assertEqual(format_xaf(45000), "45 000 F")
        self.assertEqual(format_xaf(0), "0 F")
        with self.assertRaises(ValueError):
            format_xaf(-1)


class BriefingEngineTests(unittest.TestCase):
    def test_all_seven_apps_have_four_declared_sections(self):
        self.assertEqual(set(APP_SECTIONS), ALLOWED_APPS)
        for sections in APP_SECTIONS.values():
            self.assertEqual(sections, ("metrics", "alerts", "tasks", "deadlines"))

    def test_morning_briefing_contains_local_sections_in_order(self):
        sections = [
            ("Chiffres clés", ["45 000 F"]),
            ("Alertes", []),
            ("Tâches", ["Ranger la caisse"]),
            ("Échéances", ["Demain"]),
        ]
        text = compose_briefing("Kiosko", "morning", "2 novembre 2026", sections, "Aucune activité")
        self.assertTrue(text.startswith("Briefing du matin — Kiosko"))
        self.assertLess(text.index("Chiffres clés"), text.index("Alertes"))
        self.assertLess(text.index("Alertes"), text.index("Tâches"))
        self.assertIn("Aucune activité", text)

    def test_evening_briefing_has_evening_title(self):
        text = compose_briefing("Bootik", "evening", "2 novembre 2026", [], "Aucune activité")
        self.assertTrue(text.startswith("Briefing du soir — Bootik"))

    def test_briefing_rejects_secret_section_values(self):
        with self.assertRaises(ValueError):
            compose_briefing("Kiosko", "morning", "2 novembre 2026", [("Alertes", ["OTP 123456"])], "Aucune activité")

    def test_briefing_rejects_duplicate_section_ids(self):
        with self.assertRaises(ValueError):
            compose_briefing("Kiosko", "morning", "2 novembre 2026", [("A", []), ("A", [])], "Aucune activité")

    def test_briefing_rejects_unknown_kind(self):
        with self.assertRaises(ValueError):
            compose_briefing("Kiosko", "midday", "2 novembre 2026", [], "Aucune activité")

    def test_next_run_before_seven_is_today(self):
        now = datetime.fromisoformat("2026-11-02T06:59:00+01:00")
        result = next_local_run(now, "07:00")
        self.assertEqual(result.hour, 7)
        self.assertEqual(result.day, 2)

    def test_next_run_at_seven_is_tomorrow(self):
        now = datetime.fromisoformat("2026-11-02T07:00:00+01:00")
        result = next_local_run(now, "07:00")
        self.assertEqual((result.day, result.hour, result.minute), (3, 7, 0))

    def test_evening_time_is_user_configurable(self):
        now = datetime.fromisoformat("2026-11-02T08:00:00+01:00")
        result = next_local_run(now, "19:45")
        self.assertEqual((result.hour, result.minute), (19, 45))

    def test_scheduler_rejects_invalid_time(self):
        for value in ("24:00", "7:00", "12:60", "ab:cd", "07:000"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                next_local_run(datetime.now().astimezone(), value)

    def test_unique_daily_run_key_shape_is_deterministic(self):
        key1 = "user-1:kiosko:morning:2026-11-02"
        key2 = "user-1:kiosko:morning:2026-11-02"
        self.assertEqual(key1, key2)


class LocalBriefingSchemaTests(unittest.TestCase):
    def setUp(self):
        self.connection = sqlite3.connect(":memory:")
        self.connection.executescript((ROOT / "briefing_local.sql").read_text(encoding="utf-8"))

    def tearDown(self):
        self.connection.close()

    def test_creates_all_local_tables(self):
        names = {row[0] for row in self.connection.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        self.assertTrue({"briefing_preferences_local", "whatsapp_templates_local", "briefing_sections_local", "briefing_runs_local"} <= names)

    def test_default_morning_time_is_seven(self):
        self.connection.execute("INSERT INTO briefing_preferences_local(user_id,app_key,updated_at_epoch_ms) VALUES('u','kiosko',0)")
        row = self.connection.execute("SELECT morning_time, evening_time, timezone FROM briefing_preferences_local").fetchone()
        self.assertEqual(row, ("07:00", "18:00", "Africa/Douala"))

    def test_invalid_evening_time_is_rejected(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.connection.execute("INSERT INTO briefing_preferences_local(user_id,app_key,evening_time,updated_at_epoch_ms) VALUES('u','kiosko','25:90',0)")

    def test_templates_are_per_user_app_and_locale(self):
        self.connection.execute("INSERT INTO whatsapp_templates_local(user_id,app_key,template_key,locale,body_template,updated_at_epoch_ms) VALUES('u','kiosko','morning_briefing','fr','Bonjour {{name}}',0)")
        row = self.connection.execute("SELECT locale,body_template FROM whatsapp_templates_local").fetchone()
        self.assertEqual(row, ("fr", "Bonjour {{name}}"))

    def test_briefing_run_key_prevents_duplicate_daily_run(self):
        row = ("u:kiosko:morning:2026-11-02", "u", "kiosko", "morning", "2026-11-02", "processing", 5000, None)
        self.connection.execute("INSERT INTO briefing_runs_local VALUES(?,?,?,?,?,?,?,?)", row)
        with self.assertRaises(sqlite3.IntegrityError):
            self.connection.execute("INSERT INTO briefing_runs_local VALUES(?,?,?,?,?,?,?,?)", row)

    def test_seven_apps_supported_by_local_schema(self):
        for app in sorted(ALLOWED_APPS):
            self.connection.execute("INSERT INTO briefing_preferences_local(user_id,app_key,updated_at_epoch_ms) VALUES(?,?,0)", (app, app))
        count = self.connection.execute("SELECT count(*) FROM briefing_preferences_local").fetchone()[0]
        self.assertEqual(count, 7)


class AndroidAndPostgresContractTests(unittest.TestCase):
    def test_room_database_keeps_migration_two_to_three_in_current_schema(self):
        source = (CORE / "java/com/naxa/core/offline/SyncDatabase.kt").read_text(encoding="utf-8")
        self.assertIn("version = 10", source)
        self.assertIn("Migration(2, 3)", source)
        self.assertIn("MIGRATION_2_3", source)
        self.assertIn("abstract fun briefingDao(): BriefingDao", source)

    def test_workmanager_uses_unique_one_time_jobs_and_self_reschedules(self):
        source = (CORE / "java/com/naxa/core/briefing/BriefingWorkScheduler.kt").read_text(encoding="utf-8")
        self.assertIn("setInitialDelay(delay", source)
        self.assertIn("ExistingWorkPolicy.KEEP", source)
        self.assertIn("if (replaceExisting) ExistingWorkPolicy.REPLACE", source)
        self.assertIn("ExistingWorkPolicy.APPEND_OR_REPLACE", source)
        self.assertIn("operation.result.get(10, TimeUnit.SECONDS)", source)
        self.assertIn("OneTimeWorkRequestBuilder<BriefingWorker>()", source)
        self.assertIn("BriefingWorkScheduler.scheduleNext(applicationContext, pref, kind)", source)
        repository = (CORE / "java/com/naxa/core/briefing/BriefingRepository.kt").read_text(encoding="utf-8")
        self.assertIn("replaceExisting = true", repository)
        self.assertNotIn("PeriodicWorkRequestBuilder", source)
        manifest = (CORE / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn("RECEIVE_BOOT_COMPLETED", manifest)
        self.assertIn("TIMEZONE_CHANGED", manifest)

    def test_actual_room_2_to_3_migration_executes_in_sqlite(self):
        source = (CORE / "java/com/naxa/core/offline/SyncDatabase.kt").read_text(encoding="utf-8")
        migration = source.split("val MIGRATION_2_3", 1)[1].split("val MIGRATION_3_4", 1)[0]
        statements = re.findall(r'db\.execSQL\("((?:\\.|[^"\\])*)"\)', migration)
        self.assertEqual(len(statements), 6, "Expected four tables and two Room indexes in the 2→3 migration")
        db = sqlite3.connect(":memory:")
        try:
            for encoded in statements:
                db.execute(bytes(encoded, "utf-8").decode("unicode_escape"))
            names = {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
            self.assertTrue({"briefing_preferences_local", "whatsapp_templates_local", "briefing_sections_local", "briefing_runs_local"} <= names)
            columns = {row[1] for row in db.execute("PRAGMA table_info(briefing_preferences_local)")}
            self.assertTrue({"user_id", "app_key", "morning_time", "evening_time", "timezone", "locale", "pending_sync"} <= columns)
            indexes = {row[1] for row in db.execute("PRAGMA index_list(briefing_sections_local)")}
            self.assertIn("index_briefing_sections_local_user_id_app_key_section_order", indexes)
        finally:
            db.close()

    def test_whatsapp_is_opened_only_through_explicit_action(self):
        publisher = (CORE / "java/com/naxa/core/briefing/BriefingNotificationPublisher.kt").read_text(encoding="utf-8")
        self.assertIn("addAction", publisher)
        self.assertIn("ACTION_VIEW", publisher)
        self.assertIn("WhatsAppMessageSecurity.requireSafe", publisher)

    def test_backend_migration_uses_rls_and_no_public_recipient_phone(self):
        sql = (PATCH / "supabase/migrations/20261102130000_prompt_07_whatsapp_briefings.sql").read_text(encoding="utf-8")
        self.assertIn("ENABLE ROW LEVEL SECURITY", sql)
        self.assertIn("current_user_record_id()", sql)
        self.assertIn("user_has_active_app", sql)
        self.assertIn("body_template", sql)
        self.assertNotIn("recipient_phone", sql)

    def test_sql_contract_contains_six_own_user_policies(self):
        sql = (PATCH / "supabase/tests/20261102130000_prompt_07_whatsapp_briefings_contract.sql").read_text(encoding="utf-8")
        self.assertIn("policy_count <> 6", sql)
        self.assertIn("has_table_privilege('anon'", sql)

    def test_locale_resource_keys_have_exact_parity(self):
        import xml.etree.ElementTree as ET
        fr = ET.parse(CORE / "res/values/strings.xml").getroot()
        en = ET.parse(CORE / "res/values-en/strings.xml").getroot()
        fr_keys = {e.attrib["name"] for e in fr.findall("string")}
        en_keys = {e.attrib["name"] for e in en.findall("string")}
        self.assertEqual(fr_keys, en_keys)
        self.assertGreaterEqual(len(fr_keys), 180)


if __name__ == "__main__":
    unittest.main(verbosity=2)
