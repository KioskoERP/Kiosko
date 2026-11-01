"""Static structure checks for ordered PostgreSQL migration files.

These checks catch unbalanced SQL blocks and missing migration sections; they are
not a substitute for running the PostgreSQL contract test against local Postgres.
"""
from pathlib import Path
import re
import unittest

MIGRATIONS = Path(__file__).resolve().parents[2] / "supabase" / "migrations"
EXPECTED = [
    "20261101130000_prompt_02_shared_foundation.sql",
    "20261101130100_prompt_02_subscriptions_and_payments.sql",
    "20261101130200_prompt_02_cross_cutting.sql",
]


def strip_sql_comments_and_literals(sql: str) -> str:
    """Replace comments/string/dollar-quoted bodies with spaces for delimiter lint."""
    out = []
    i = 0
    n = len(sql)
    while i < n:
        if sql.startswith("--", i):
            j = sql.find("\n", i)
            if j < 0:
                out.append(" " * (n - i)); break
            out.append(" " * (j - i)); i = j; continue
        if sql.startswith("/*", i):
            j = sql.find("*/", i + 2)
            if j < 0:
                raise AssertionError("Unterminated block comment")
            out.append(" " * (j + 2 - i)); i = j + 2; continue
        if sql[i] == "'":
            start = i; i += 1
            while i < n:
                if sql[i] == "'":
                    if i + 1 < n and sql[i + 1] == "'":
                        i += 2; continue
                    i += 1; break
                if sql[i] == "\\":
                    i += 2
                else:
                    i += 1
            else:
                raise AssertionError("Unterminated SQL single-quoted string")
            out.append(" " * (i - start)); continue
        if sql[i] == '"':
            start = i; i += 1
            while i < n:
                if sql[i] == '"':
                    if i + 1 < n and sql[i + 1] == '"':
                        i += 2; continue
                    i += 1; break
                i += 1
            else:
                raise AssertionError("Unterminated SQL quoted identifier")
            out.append(" " * (i - start)); continue
        if sql[i] == "$":
            m = re.match(r"\$[A-Za-z_0-9]*\$", sql[i:])
            if m:
                tag = m.group(0); start = i; i += len(tag)
                j = sql.find(tag, i)
                if j < 0:
                    raise AssertionError(f"Unterminated dollar quote {tag}")
                i = j + len(tag)
                out.append(" " * (i - start)); continue
        out.append(sql[i]); i += 1
    return "".join(out)


class MigrationStructureTests(unittest.TestCase):
    def test_three_ordered_migrations_exist(self):
        found = sorted(p.name for p in MIGRATIONS.glob("2026110113*_prompt_02_*.sql"))
        self.assertEqual(found, EXPECTED)

    def test_transaction_and_delimiters_are_balanced(self):
        for name in EXPECTED:
            with self.subTest(migration=name):
                raw = (MIGRATIONS / name).read_text(encoding="utf-8")
                clean = strip_sql_comments_and_literals(raw)
                self.assertEqual(clean.count("("), clean.count(")"))
                self.assertEqual(len(re.findall(r"\bBEGIN\s*;", clean, re.I)), 1)
                self.assertEqual(len(re.findall(r"\bCOMMIT\s*;", clean, re.I)), 1)
                self.assertTrue(clean.rstrip().endswith(";"))

    def test_required_tables_appear_in_migration_sequence(self):
        text = "\n".join((MIGRATIONS / n).read_text(encoding="utf-8") for n in EXPECTED)
        required = [
            "outlets", "users", "roles", "user_roles", "devices", "clients", "client_apps",
            "sales_reps", "partners", "payments", "payment_matches", "promo_codes", "referrals",
            "partner_commissions", "notifications", "notification_preferences", "audit_log",
            "app_versions", "parser_rules", "support_tickets", "backups",
        ]
        for table in required:
            with self.subTest(table=table):
                self.assertRegex(text, rf"CREATE TABLE public\.{table}\b")

    def test_each_migration_is_marked_preparation_only(self):
        for name in EXPECTED:
            with self.subTest(migration=name):
                text = (MIGRATIONS / name).read_text(encoding="utf-8")
                self.assertIn("PREPARED ONLY", text)

    def test_new_tables_revoke_default_api_role_grants(self):
        pairs = [
            ("20261101130000_prompt_02_shared_foundation.sql", "FROM anon, authenticated;"),
            ("20261101130100_prompt_02_subscriptions_and_payments.sql", "FROM anon, authenticated;"),
            ("20261101130200_prompt_02_cross_cutting.sql", "FROM anon, authenticated;"),
        ]
        for name, expected in pairs:
            with self.subTest(migration=name):
                text = (MIGRATIONS / name).read_text(encoding="utf-8")
                self.assertIn("REVOKE ALL ON TABLE", text)
                self.assertIn(expected, text)

    def test_dictionary_lists_all_prompt_02_entities(self):
        dictionary = (Path(__file__).resolve().parents[2] / "docs" / "data-dictionary.md").read_text(encoding="utf-8")
        required = [
            "organizations", "outlets", "users", "roles", "user_roles", "devices", "clients",
            "client_apps", "sales_reps", "partners", "plans", "subscriptions", "payments",
            "payment_matches", "promo_codes", "referrals", "partner_commissions", "notifications",
            "notification_preferences", "audit_log", "app_versions", "parser_rules", "support_tickets",
            "backups", "sync_queue",
        ]
        for entity in required:
            with self.subTest(entity=entity):
                self.assertRegex(dictionary, rf"\\|\\s+`{entity}`(?:\\s+\\(SQLite/Room\\))?\\s+\\|")

    def test_french_and_english_resource_keys_match(self):
        import xml.etree.ElementTree as ET
        root = Path(__file__).resolve().parents[2] / "core" / "shared" / "src" / "main" / "res"
        fr = ET.parse(root / "values" / "strings.xml").getroot()
        en = ET.parse(root / "values-en" / "strings.xml").getroot()
        fr_keys = {node.attrib["name"] for node in fr.findall("string")}
        en_keys = {node.attrib["name"] for node in en.findall("string")}
        self.assertTrue(fr_keys)
        self.assertEqual(fr_keys, en_keys)
