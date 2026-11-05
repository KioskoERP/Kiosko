"""Static contract checks for Prompt 0.3 security/RLS migrations and scenarios.

These checks are intentionally local and do not mutate Supabase. The full
PostgreSQL RLS scenario suite is supabase/tests/2026110113_prompt_03_rls_scenarios.sql.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
MIGRATION = ROOT / "supabase" / "migrations" / "20261101130300_prompt_03_security_rls.sql"
SCENARIOS = ROOT / "supabase" / "tests" / "2026110113_prompt_03_rls_scenarios.sql"


class Prompt03RlsContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.sql = MIGRATION.read_text(encoding="utf-8")
        cls.scenarios = SCENARIOS.read_text(encoding="utf-8")

    def test_migration_is_additive_and_prepared_only(self):
        self.assertIn("PREPARED ONLY", self.sql)
        self.assertIn("DEPENDS ON Prompt 0.2", self.sql)
        self.assertTrue(self.sql.lstrip().startswith("--"))
        self.assertIn("BEGIN;", self.sql)
        self.assertIn("COMMIT;", self.sql)

    def test_required_helpers_exist(self):
        for name in (
            "current_user_record_id", "has_global_role", "is_admin", "has_org_role",
            "has_outlet_role", "is_org_member", "can_read_outlet", "can_write_outlet",
            "outlet_ids", "is_sales_or_partner", "has_valid_subscription",
            "can_access_transaction_scope", "can_write_transaction_scope",
            "can_view_subscription", "can_open_payment_screen", "can_view_user", "has_valid_org_app",
        ):
            with self.subTest(function=name):
                self.assertRegex(self.sql, rf"CREATE OR REPLACE FUNCTION private\.{name}\b")

    def test_definer_functions_pin_empty_search_path(self):
        functions = []
        for match in re.finditer(
            r"CREATE OR REPLACE FUNCTION\s+([a-z_]+\.[a-z_]+)",
            self.sql,
            flags=re.IGNORECASE,
        ):
            body_start = match.start()
            as_match = re.search(
                r"\nAS \$[A-Za-z_0-9]*\$",
                self.sql[match.end():],
                flags=re.IGNORECASE,
            )
            self.assertIsNotNone(as_match, f"Missing dollar-quote body for {match.group(1)}")
            header_end = match.end() + as_match.start()
            functions.append((match.group(1).lower(), self.sql[body_start:header_end]))

        private_functions = [(name, header) for name, header in functions if name.startswith("private.")]
        public_functions = [(name, header) for name, header in functions if name.startswith("public.")]
        self.assertEqual(len(private_functions), 27)
        self.assertEqual({name for name, _ in public_functions},
                         {"public.acknowledge_payment", "public.admin_subscription_summary"})

        for name, declaration in private_functions:
            with self.subTest(function=name):
                self.assertIn("SECURITY DEFINER", declaration.upper())
                self.assertRegex(declaration, r"SET search_path\s*=\s*''")

        for name, declaration in public_functions:
            with self.subTest(function=name):
                self.assertIn("SECURITY INVOKER", declaration.upper())
                self.assertNotIn("SECURITY DEFINER", declaration.upper())

    def test_authorization_does_not_use_user_editable_metadata(self):
        self.assertNotIn("raw_user_meta_data", self.sql)
        self.assertNotIn("user_metadata", self.sql)

    def test_manager_scope_is_outlet_exact_and_parent_scope_is_org_wide(self):
        self.assertIn("ur.outlet_id = p_outlet_id", self.sql)
        self.assertIn("ARRAY['owner','mother_account','org_admin']", self.sql)
        self.assertIn("ARRAY['manager','operator','viewer']", self.sql)
        self.assertIn("FOREIGN KEY (organization_id, outlet_id)", self.sql)

    def test_platform_admin_sales_and_partner_are_denied_transaction_rows(self):
        fn = self.sql.split("CREATE OR REPLACE FUNCTION private.can_access_transaction_scope", 1)[1]
        fn = fn.split("$$;", 1)[0]
        self.assertIn("NOT (SELECT private.is_admin())", fn)
        self.assertIn("NOT (SELECT private.is_sales_or_partner())", fn)
        self.assertIn("'sales_rep','partner'", self.sql)

    def test_subscription_grace_is_configurable_and_enforced(self):
        self.assertIn("ADD COLUMN IF NOT EXISTS grace_days", self.sql)
        self.assertIn("s.expires_at + make_interval(days => COALESCE(s.grace_days, pl.grace_days, 0)) >= now()", self.sql)
        self.assertIn("s.status = 'past_due'", self.sql)
        self.assertIn("s.expires_at IS NOT NULL", self.sql)

    def test_payment_screen_exception_is_separate_from_app_data(self):
        self.assertIn("private.can_open_payment_screen", self.sql)
        self.assertIn("public.acknowledge_payment", self.sql)
        self.assertIn("INSERT INTO public.payment_claims", self.sql)
        self.assertNotIn("INSERT INTO public.payments", self.sql)
        self.assertIn("Payment screen access denied", self.sql)

    def test_public_rpc_wrappers_are_invoker_and_privileged_logic_is_private(self):
        public_ack = self.sql.split("CREATE OR REPLACE FUNCTION public.acknowledge_payment", 1)[1]
        public_ack = public_ack.split("REVOKE ALL ON FUNCTION public.acknowledge_payment", 1)[0]
        self.assertIn("SECURITY INVOKER", public_ack.upper())
        self.assertNotIn("SECURITY DEFINER", public_ack.upper())

        private_ack = self.sql.split("CREATE OR REPLACE FUNCTION private.acknowledge_payment", 1)[1]
        private_ack = private_ack.split("REVOKE ALL ON FUNCTION private.acknowledge_payment", 1)[0]
        self.assertIn("SECURITY DEFINER", private_ack.upper())
        self.assertIn("SET search_path = ''", private_ack)

        public_admin = self.sql.split("CREATE OR REPLACE FUNCTION public.admin_subscription_summary", 1)[1]
        public_admin = public_admin.split("REVOKE ALL ON FUNCTION public.admin_subscription_summary", 1)[0]
        self.assertIn("SECURITY INVOKER", public_admin.upper())
        self.assertNotIn("SECURITY DEFINER", public_admin.upper())

    def test_payment_screen_is_parent_or_assigned_manager_only(self):
        section = self.sql.split("CREATE OR REPLACE FUNCTION private.can_open_payment_screen", 1)[1]
        section = section.split("CREATE OR REPLACE FUNCTION", 1)[0]
        self.assertIn("ARRAY['owner','mother_account','org_admin']", section)
        self.assertIn("ARRAY['manager']", section)
        self.assertNotIn("can_read_outlet", section)
        self.assertIn("s.status NOT IN ('cancelled','suspended')", section)

    def test_outlet_enumeration_is_declared_after_valid_subscription_helper(self):
        helper = self.sql.index("CREATE OR REPLACE FUNCTION private.has_valid_org_app")
        outlet_ids = self.sql.index("CREATE OR REPLACE FUNCTION private.outlet_ids")
        self.assertLess(helper, outlet_ids)
        section = self.sql[outlet_ids:self.sql.index("CREATE OR REPLACE FUNCTION", outlet_ids + 1)]
        self.assertIn("private.has_valid_org_app", section)

    def test_payment_acknowledgement_is_audited_without_creating_payment(self):
        self.assertIn("SET payment_acknowledged_at = now()", self.sql)
        self.assertIn("'payment.acknowledged'", self.sql)
        self.assertIn("INSERT INTO public.payment_claims", self.sql)
        self.assertNotIn("INSERT INTO public.payments", self.sql)

    def test_admin_rpc_returns_only_aggregate_columns(self):
        signature = self.sql.split("CREATE OR REPLACE FUNCTION public.admin_subscription_summary()", 1)[1]
        signature = signature.split("LANGUAGE plpgsql", 1)[0]
        for field in ("app_code", "subscription_status", "subscription_count", "matched_payment_count", "matched_amount_xaf"):
            self.assertIn(field, signature)
        for forbidden in ("payment_id", "client_id", "organization_id", "provider_reference"):
            self.assertNotIn(forbidden, signature)

    def test_notification_delivery_status_is_server_controlled(self):
        self.assertIn(
            "GRANT UPDATE (read_at, action_done_at) ON public.notifications TO authenticated;",
            self.sql,
        )
        self.assertNotIn(
            "GRANT UPDATE (status, read_at, action_done_at) ON public.notifications TO authenticated;",
            self.sql,
        )

    def test_restricted_transaction_tables_have_no_direct_write_grants(self):
        self.assertNotRegex(self.sql, r"GRANT (?:INSERT|UPDATE|DELETE|ALL)[^;]*ON public\.(?:payments|payment_records|payment_matches)")
        self.assertIn("REVOKE ALL ON TABLE", self.sql)
        self.assertIn("FROM anon, authenticated;", self.sql)

    def test_future_public_objects_default_to_no_api_privileges(self):
        self.assertIn("ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public", self.sql)
        self.assertIn("REVOKE ALL ON TABLES FROM anon, authenticated, service_role", self.sql)
        self.assertIn("REVOKE ALL ON SEQUENCES FROM anon, authenticated, service_role", self.sql)
        self.assertIn("REVOKE ALL ON FUNCTIONS FROM anon, authenticated, service_role", self.sql)
        self.assertIn("ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA private", self.sql)
        self.assertIn("REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC", self.sql)

    def test_legacy_private_helper_argument_names_are_preserved(self):
        # Existing baseline helpers already have these argument names. PostgreSQL
        # rejects renaming function arguments through CREATE OR REPLACE FUNCTION.
        self.assertRegex(self.sql, r"CREATE OR REPLACE FUNCTION private\.has_org_role\(org_id uuid, allowed_roles text\[\]\)")
        self.assertRegex(self.sql, r"CREATE OR REPLACE FUNCTION private\.is_org_member\(org_id uuid\)")

    def test_rls_scenario_script_has_balanced_dollar_quotes(self):
        tags = re.findall(r"\$[A-Za-z_0-9]*\$", self.scenarios)
        self.assertTrue(tags, "Expected dollar-quoted PL/pgSQL test blocks")
        for tag in set(tags):
            with self.subTest(tag=tag):
                self.assertEqual(tags.count(tag) % 2, 0, f"Unbalanced SQL dollar quote: {tag}")
        self.assertNotRegex(self.scenarios, r"(?mi)^\s*DO\s+\$(?!\$)")
        self.assertIn("SELECT extensions.ok(true, 'Prompt 0.3 RLS scenarios passes');", self.scenarios)
        self.assertIn("SELECT * FROM extensions.finish();", self.scenarios)
        self.assertRegex(self.scenarios.rstrip(), r"ROLLBACK;\s*$")

    def test_all_managed_tables_have_rls_enabled(self):
        names = (
            "organizations", "profiles", "organization_members", "app_installations", "audit_events",
            "payment_records", "plans", "subscriptions", "localized_content", "sync_receipts",
            "outlets", "users", "roles", "user_roles", "devices", "clients", "client_apps",
            "sales_reps", "partners", "payments", "payment_matches", "promo_codes", "referrals",
            "partner_commissions", "notifications", "notification_preferences", "audit_log",
            "app_versions", "parser_rules", "support_tickets", "backups", "client_outlets", "payment_claims",
        )
        for name in names:
            with self.subTest(table=name):
                self.assertRegex(self.sql, rf"ALTER TABLE public\.{name} ENABLE ROW LEVEL SECURITY")

    def test_every_required_rls_scenario_has_sql_assertions_and_expected_notice(self):
        for scenario in range(1, 9):
            with self.subTest(scenario=scenario):
                self.assertIn(f"PASS {scenario}", self.scenarios)
        for phrase in (
            "mother account", "manager", "no cross-tenant", "platform admin",
            "sales representative", "partner", "grace period", "J'ai payé",
        ):
            with self.subTest(phrase=phrase):
                self.assertIn(phrase.lower(), self.scenarios.lower())

    def test_payment_recovery_fr_en_resources_match(self):
        import xml.etree.ElementTree as ET
        fr_path = ROOT / "core" / "shared" / "src" / "main" / "res" / "values" / "strings.xml"
        en_path = ROOT / "core" / "shared" / "src" / "main" / "res" / "values-en" / "strings.xml"
        fr = {x.attrib["name"] for x in ET.parse(fr_path).getroot().findall("string")}
        en = {x.attrib["name"] for x in ET.parse(en_path).getroot().findall("string")}
        required = {
            "payment_acknowledgement_action",
            "payment_acknowledgement_submitted",
            "payment_acknowledgement_pending",
            "payment_acknowledgement_not_confirmation",
            "subscription_grace_notice",
            "subscription_expired_payment_only",
        }
        self.assertTrue(required.issubset(fr))
        self.assertTrue(required.issubset(en))
        self.assertEqual(fr, en)

    def test_test_script_rolls_back_all_fixtures(self):
        self.assertTrue(self.scenarios.rstrip().endswith("ROLLBACK;"))
        self.assertIn("disposable local Supabase", self.scenarios)


if __name__ == "__main__":
    unittest.main()
