import os
import re
import sqlite3
import sys
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

PATCH = Path(__file__).resolve().parents[2]


class ContractArtifactTests(unittest.TestCase):
    def test_local_sqlite_schema_executes_and_contains_all_seven_app_stores(self):
        db = sqlite3.connect(":memory:")
        db.executescript((PATCH / "local-schema/sync_queue.sql").read_text(encoding="utf-8"))
        db.executescript((PATCH / "local-schema/offline_records.sql").read_text(encoding="utf-8"))
        tables = {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        expected = {"sync_queue", "sync_clock_checkpoint", "sync_clock_guard", "kiosko_records", "bootik_records", "zipple_records",
                    "naxa_services_records", "cotiz_records", "loyable_records", "naxa_hotel_records"}
        self.assertTrue(expected.issubset(tables))
        columns = {row[1] for row in db.execute("PRAGMA table_info(sync_queue)")}
        self.assertIn("immutable_source", columns)
        self.assertIn("server_payload_json", columns)
        self.assertIn("operation_id", columns)
        db.close()

    def test_room_sync_queue_columns_match_local_ddl(self):
        db = sqlite3.connect(":memory:")
        db.executescript((PATCH / "local-schema/sync_queue.sql").read_text(encoding="utf-8"))
        actual = {row[1] for row in db.execute("PRAGMA table_info(sync_queue)")}
        kotlin = (PATCH / "core/shared/src/main/java/com/naxa/core/offline/SyncEntities.kt").read_text(encoding="utf-8")
        block = kotlin.split("data class SyncQueueEntity(", 1)[1].split("\n)", 1)[0]
        properties = re.findall(r"@ColumnInfo\(name = \"([^\"]+)\"\) val \w+|\bval (\w+):", block)
        declared = {column or prop for column, prop in properties}
        self.assertEqual(declared, actual)
        db.close()

    def test_fr_en_resources_have_exact_key_parity_and_valid_xml(self):
        fr_path = PATCH / "core/shared/src/main/res/values/strings.xml"
        en_path = PATCH / "core/shared/src/main/res/values-en/strings.xml"
        fr_root, en_root = ET.parse(fr_path).getroot(), ET.parse(en_path).getroot()
        fr = {node.attrib["name"] for node in fr_root.findall("string")}
        en = {node.attrib["name"] for node in en_root.findall("string")}
        self.assertEqual(fr, en, f"FR-only: {sorted(fr-en)}; EN-only: {sorted(en-fr)}")

    def test_prompt_04_and_05_migrations_are_ordered_and_prepared_only(self):
        p04 = PATCH / "supabase/migrations/20261102100000_prompt_04_admin_provisioning.sql"
        p05 = PATCH / "supabase/migrations/20261102110000_prompt_05_offline_sync.sql"
        s04, s05 = p04.read_text(encoding="utf-8"), p05.read_text(encoding="utf-8")
        self.assertTrue(s04.startswith("-- Kiosko Prompt 0.4"))
        self.assertTrue(s05.startswith("-- Kiosko Prompt 0.5"))
        self.assertLess(p04.name, p05.name)
        self.assertTrue(s04.strip().endswith("COMMIT;"))
        self.assertTrue(s05.strip().endswith("COMMIT;"))
        for token in ("finalize_client_account", "finalize_staff_account", "complete_first_password_change",
                      "register_current_device", "revoke_user_device", "record_login_result",
                      "list_manual_password_reset_requests", "complete_manual_password_reset"):
            self.assertIn(token, s04)
        for token in ("sync_documents_kiosko", "sync_documents_bootik", "sync_documents_zipple",
                      "sync_documents_naxa_services", "sync_documents_cotiz", "sync_documents_loyable",
                      "sync_documents_naxa_hotel", "sync_payload_is_safe", "apply_sync_batch",
                      "sync_documents_correction_target_fk", "SERVER_RECORD_WINS", "STALE_BASE_VERSION"):
            self.assertIn(token, s05)
        self.assertIn("REVOKE ALL ON TABLE public.account_security FROM PUBLIC, anon, authenticated", s04)
        self.assertIn("GRANT EXECUTE ON FUNCTION private.apply_sync_batch", s05)
        self.assertIn("REVOKE ALL ON FUNCTION public.apply_sync_batch", s05)

    def test_signup_is_disabled_in_local_supabase_configuration(self):
        config = (PATCH / "supabase/config.toml").read_text(encoding="utf-8")
        self.assertRegex(config, r"(?m)^enable_signup\s*=\s*false$")
        self.assertRegex(config, r"(?m)^enable_anonymous_sign_ins\s*=\s*false$")
        self.assertRegex(config, r"(?m)^\[auth\.email\]$")

    def test_edge_functions_do_not_embed_service_role_credentials(self):
        functions = list((PATCH / "supabase/functions").glob("*/index.ts"))
        self.assertGreaterEqual(len(functions), 8)
        for path in functions:
            source = path.read_text(encoding="utf-8")
            self.assertIn("Deno.serve", source, path.name)
            self.assertNotRegex(source, r"(eyJhbGciOi|service_role_[A-Za-z0-9]{20,})", path.name)
        # Android clients only receive the publishable/anon key and user JWT; never the service key.
        android_sources = list((PATCH / "core/shared/src/main/java").rglob("*.kt"))
        for path in android_sources:
            self.assertNotIn("SUPABASE_SERVICE_ROLE_KEY", path.read_text(encoding="utf-8"), str(path))

    def test_room_repository_rejects_stale_updates_and_mutation_of_immutable_sources(self):
        source = (PATCH / "core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt").read_text(encoding="utf-8")
        for marker in (
            '"Local base version is stale; reload the record before editing"',
            '"SMS-derived source rows are immutable; append a correction"',
            '"A correction must target an immutable source row"',
            '"A correction reason is mandatory"',
            'database.runInTransaction {',
        ):
            self.assertIn(marker, source)

    def test_postgres_contracts_cover_04_and_05_security_boundaries(self):
        p04 = (PATCH / "supabase/tests/20261102100000_prompt_04_admin_provisioning_contract.sql").read_text(encoding="utf-8")
        p05 = (PATCH / "supabase/tests/20261102110000_prompt_05_offline_sync_contract.sql").read_text(encoding="utf-8")
        self.assertIn("account_security RLS is not enabled", p04)
        self.assertIn("can_provision_account must be SECURITY INVOKER", p04)
        self.assertIn("finalize_client_account must be service_role-only", p04)
        self.assertIn("apply_sync_batch must be service_role-only", p05)
        self.assertIn("sync_documents is not partitioned", p05)
        self.assertIn("sync_receipts_device_operation_unique", p05)

    def test_admin_and_sync_edge_endpoints_never_send_passwords_or_sms(self):
        admin = (PATCH / "supabase/functions/admin-provision-account/index.ts").read_text(encoding="utf-8")
        reset = (PATCH / "supabase/functions/admin-process-reset/index.ts").read_text(encoding="utf-8")
        sync = (PATCH / "supabase/functions/sync-batch/index.ts").read_text(encoding="utf-8")
        self.assertIn("HAND_TO_USER_SECURELY_NO_SMS", admin)
        self.assertIn("HAND_TO_VERIFIED_USER_SECURELY_NO_SMS", reset)
        self.assertIn("auth.getUser()", sync)
        self.assertIn("session_id", sync)
        self.assertIn('operations.length > 50', sync)

    def test_android_clock_guard_persists_high_water_mark_across_reboots(self):
        entities = (PATCH / "core/shared/src/main/java/com/naxa/core/offline/SyncEntities.kt").read_text(encoding="utf-8")
        database = (PATCH / "core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt").read_text(encoding="utf-8")
        guard = (PATCH / "core/shared/src/main/java/com/naxa/core/offline/OfflineClockGuard.kt").read_text(encoding="utf-8")
        policy = (PATCH / "core/shared/src/main/java/com/naxa/core/offline/OfflineAccessPolicy.kt").read_text(encoding="utf-8")
        self.assertIn("sync_clock_guard", entities)
        self.assertIn("advanceGuardState", database)
        self.assertIn("lastObservedWallMs", guard)
        self.assertIn("lastObservedWallMs", policy)
        self.assertIn("Never lower the high-water mark", guard)


if __name__ == "__main__":
    unittest.main(verbosity=2)
