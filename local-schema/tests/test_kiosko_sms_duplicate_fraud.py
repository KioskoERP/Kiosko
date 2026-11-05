from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


class KioskoSmsDuplicateFraudTests(unittest.TestCase):
    def test_database_canonicalizes_sms_identity_and_persists_duplicate_alerts(self):
        migration = read("supabase/migrations/20261104100000_kiosko_sms_duplicate_fraud.sql")
        self.assertIn("kiosko_sms_duplicate_fraud_alerts", migration)
        self.assertIn("kiosko_sms_duplicate_receipt_status", migration)
        self.assertIn("SECURITY INVOKER", migration)
        self.assertIn("validate_kiosko_sms_transaction_identity", migration)
        self.assertIn("SMS_TRANSACTION_ENTITY_KEY_MISMATCH", migration)
        self.assertIn("sync_receipts_duplicate_sms_fraud", migration)
        self.assertIn("DUPLICATE_TRANSACTION_ID_FRAUD", migration)
        self.assertIn("count_for_balances', false", migration)
        self.assertIn("ON CONFLICT (", migration)
        self.assertIn("REVOKE ALL ON TABLE public.kiosko_sms_duplicate_fraud_alerts FROM PUBLIC, anon, authenticated", migration)
        self.assertNotIn("raw_sms", migration.lower())
        self.assertNotIn("sms_body", migration.lower())

    def test_sync_edge_normalizes_transaction_identity_and_returns_fraud_rejection(self):
        edge = read("supabase/functions/sync-batch/index.ts")
        self.assertIn('entityType !== "sms_transaction"', edge)
        self.assertIn("entity_key:", edge)
        self.assertIn("providerCode", edge)
        self.assertIn("immutable_source: true", edge)
        self.assertIn("DUPLICATE_TRANSACTION_ID_FRAUD", edge)
        self.assertIn("fraud_flag: true", edge)
        self.assertIn("count_for_balances: false", edge)
        self.assertIn("SMS_TRANSACTIONS_ARE_APPEND_ONLY", edge)
        self.assertIn("INVALID_SMS_TRANSACTION_OPERATION_ID", edge)
        self.assertIn('admin.rpc("kiosko_sms_duplicate_receipt_status"', edge)
        self.assertIn('receipt.outcome === "rejected"', edge)
        self.assertIn('receipt.error_code === "DUPLICATE_TRANSACTION_ID_FRAUD"', edge)
        self.assertNotIn('rawResult.error_code === "SERVER_RECORD_WINS"', edge)

    def test_database_contract_exercises_duplicate_retry_and_outlet_isolation(self):
        contract = read("supabase/tests/20261104100000_kiosko_sms_duplicate_fraud_contract.sql")
        self.assertIn("INSERT INTO public.sync_documents", contract)
        self.assertIn("EXCEPTION WHEN SQLSTATE '22023'", contract)
        self.assertIn("v_mismatch_rejected := true", contract)
        self.assertIn("A non-canonical SMS entity key was not rejected", contract)
        self.assertIn("DUPLICATE_TRANSACTION_ID_FRAUD", contract)
        self.assertIn("count_for_balances", contract)
        self.assertIn("ON CONFLICT DO NOTHING", contract)
        self.assertIn("Technical retry created a second fraud alert", contract)
        self.assertIn("tgrelid='public.sync_documents'::regclass", contract)
        self.assertIn("tgrelid='public.sync_receipts'::regclass", contract)
        self.assertIn("Canonical transaction scope is wrong", contract)
        self.assertIn("Non-SMS conflict was incorrectly changed", contract)
        self.assertIn("Sensitive SMS content was persisted", contract)

    def test_documentation_keeps_fees_and_customer_sms_out_of_account_balances(self):
        docs = read("docs/KIOSKO_ORANGE_MONEY_SMS_ACCOUNTING.md")
        self.assertIn("DUPLICATE_TRANSACTION_ID_FRAUD", docs)
        self.assertIn("ne génère aucun mouvement comptable", docs)
        self.assertIn("Approvisionnement", docs)
        self.assertIn("Stock cash", docs)
        self.assertIn("Solde commission", docs)
        self.assertIn("Les frais facturés au client sont une information de transaction.", docs)
        self.assertIn("ne sont jamais ajoutés ni soustraits", docs)


if __name__ == "__main__":
    unittest.main(verbosity=2)
