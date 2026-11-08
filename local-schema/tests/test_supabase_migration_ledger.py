"""Supabase migration filename/history and baseline reconciliation contracts."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
MIGRATIONS = ROOT / "supabase" / "migrations"

EXPECTED_VERSIONS = [
    "20261101115716_0001_shared_foundation.sql",
    "20261101115731_0002_subscriptions_payments.sql",
    "20261101115734_0003_cross_cutting.sql",
    "20261101115833_0004_enable_rls_and_tenant_policies.sql",
    "20261101115940_0005_create_private_rls_helpers.sql",
    "20261101115953_0006_rewire_rls_policies_to_private_helpers.sql",
    "20261101120002_0007_tune_rls_and_index_foreign_keys.sql",
    "20261101130000_prompt_02_shared_foundation.sql",
    "20261101130100_prompt_02_subscriptions_and_payments.sql",
    "20261101130200_prompt_02_cross_cutting.sql",
    "20261101130300_prompt_03_security_rls.sql",
    "20261102100000_prompt_04_admin_provisioning.sql",
    "20261102110000_prompt_05_offline_sync.sql",
    "20261102120000_prompt_06_notifications.sql",
    "20261102130000_prompt_07_whatsapp_briefings.sql",
    "20261102140000_prompt_08_subscriptions_access.sql",
    "20261102140100_prompt_08_verified_offers.sql",
    "20261102150000_prompt_10_admin_console.sql",
    "20261102160000_prompt_11_apk_security_exports.sql",
    "20261104100000_kiosko_sms_duplicate_fraud.sql",
    "20261104132000_kiosko_login_outlet_selection.sql",
    "20261107170000_kiosko_prompt_15_device_recovery.sql",
    "20261107180000_kiosko_same_sms_event_cross_device_dedupe.sql",
]


class SupabaseMigrationLedgerTests(unittest.TestCase):
    def test_all_migration_files_have_unique_fourteen_digit_versions(self):
        names = sorted(path.name for path in MIGRATIONS.glob("*.sql"))
        self.assertEqual(names, EXPECTED_VERSIONS)
        versions = [name[:14] for name in names]
        self.assertTrue(all(re.fullmatch(r"\d{14}", version) for version in versions))
        self.assertEqual(len(versions), len(set(versions)))

    def test_all_migration_and_sql_test_dollar_quotes_are_balanced(self):
        sql_files = sorted(MIGRATIONS.glob("*.sql")) + sorted((ROOT / "supabase" / "tests").glob("*.sql"))
        self.assertTrue(sql_files)
        for path in sql_files:
            with self.subTest(path=path.relative_to(ROOT).as_posix()):
                sql = path.read_text(encoding="utf-8")
                tags = re.findall(r"\$[A-Za-z_0-9]*\$", sql)
                for tag in set(tags):
                    self.assertEqual(tags.count(tag) % 2, 0, f"Unbalanced {tag} in {path.name}")
                self.assertNotRegex(sql, r"(?mi)^\s*DO\s+\$(?:\r?\n|$)")

    def test_historical_security_checkpoints_are_explicitly_superseded(self):
        expected = {
            "20261101115833_0004_enable_rls_and_tenant_policies.sql": "20261101130300_prompt_03_security_rls.sql",
            "20261101115940_0005_create_private_rls_helpers.sql": "20261101130300_prompt_03_security_rls.sql",
            "20261101115953_0006_rewire_rls_policies_to_private_helpers.sql": "20261101130300_prompt_03_security_rls.sql",
        }
        for name, successor in expected.items():
            with self.subTest(migration=name):
                content = (MIGRATIONS / name).read_text(encoding="utf-8")
                self.assertIn("HISTORICAL LEDGER CHECKPOINT", content)
                self.assertIn(successor, content)
                self.assertIn("SELECT 1;", content)

    def test_foreign_key_indexes_from_historical_0007_are_reproducible(self):
        sql = (MIGRATIONS / "20261101120002_0007_tune_rls_and_index_foreign_keys.sql").read_text(encoding="utf-8")
        for index in (
            "audit_events_actor_user_id_idx",
            "organization_members_user_id_idx",
            "payment_records_organization_id_idx",
            "payment_records_subscription_id_idx",
            "subscriptions_plan_id_idx",
        ):
            with self.subTest(index=index):
                self.assertIn(index, sql)
                self.assertIn("CREATE INDEX IF NOT EXISTS", sql)


if __name__ == "__main__":
    unittest.main()
