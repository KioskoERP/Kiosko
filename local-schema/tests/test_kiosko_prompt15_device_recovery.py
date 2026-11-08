from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


class KioskoPrompt15DeviceRecoveryTests(unittest.TestCase):
    def test_sms_event_identity_is_stable_across_devices_and_reinstalls(self):
        identity = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsEventIdentity.kt")
        tests = read("core/shared/src/test/java/com/naxa/core/offline/KioskoSmsEventIdentityTest.kt")
        material_start = identity.index("val material = ")
        material_end = identity.index("\n", material_start)
        material = identity[material_start:material_end]
        self.assertIn("organizationId", material)
        self.assertIn("outletId", material)
        self.assertIn("normalizedSender", material)
        self.assertIn("timestampEpochMs", material)
        self.assertIn("normalizedBody", material)
        self.assertNotIn("deviceId", material)
        self.assertNotIn("sourceMessageId", material)
        self.assertIn("sameMessageOnDifferentDevicesHasSameStableEventId", tests)
        self.assertIn("differentAndroidInboxRowIdsDoNotChangeCrossDeviceIdentity", tests)

    def test_live_receiver_uses_the_same_inbox_timestamp_as_history_import(self):
        receiver = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsBroadcastReceiver.kt")
        self.assertIn("findInboxMessageReference", receiver)
        self.assertIn("Telephony.Sms.DATE", receiver)
        self.assertIn("receivedAtEpochMs = inboxReference?.receivedAtEpochMs ?: messageTimestamp", receiver)
        self.assertIn("sourceMessageId = inboxReference?.rowId", receiver)

    def test_room_schema_persists_last_import_cursor_and_migrates_v8_to_v9(self):
        entities = read("core/shared/src/main/java/com/naxa/core/accounting/KioskoAccountingEntities.kt")
        database = read("core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt")
        self.assertIn('name = "history_imported_through_epoch_ms"', entities)
        self.assertIn("version = 11", database)
        self.assertIn("val MIGRATION_8_9 = object : Migration(8, 9)", database)
        self.assertIn("val MIGRATION_9_10 = object : Migration(9, 10)", database)
        self.assertIn("ALTER TABLE kiosko_sms_outlet_settings ADD COLUMN history_imported_through_epoch_ms INTEGER", database)
        self.assertIn("ALTER TABLE kiosko_sms_outlet_settings ADD COLUMN server_recovery_cursor TEXT", database)
        self.assertIn("KioskoOfflineDatabase.MIGRATION_8_9", database)
        self.assertIn("KioskoOfflineDatabase.MIGRATION_9_10", database)
        self.assertIn("val MIGRATION_10_11 = object : Migration(10, 11)", database)
        self.assertIn("KioskoOfflineDatabase.MIGRATION_10_11", database)
        self.assertIn("kiosko_multi_service_openings", database)
        self.assertIn('name = "server_recovery_cursor"', entities)

    def test_import_resumes_from_server_cursor_with_overlap_and_persists_progress(self):
        repository = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt")
        self.assertIn("session.smsImportSinceEpochMs", repository)
        self.assertIn("SMS_IMPORT_OVERLAP_MS", repository)
        self.assertIn("Telephony.Sms.DATE} >= ?", repository)
        self.assertIn("historyImportedThroughEpochMs = maxOf(", repository)
        self.assertIn("maxCandidateDateEpochMs", repository)
        self.assertIn("SMS_IMPORT_OVERLAP_MS = 7L * 24L * 60L * 60L * 1000L", repository)

    def test_managed_login_receives_authenticated_server_watermark_after_device_registration(self):
        client = read("core/shared/src/main/java/com/naxa/core/security/KioskoManagedAuthClient.kt")
        gate = read("core/shared/src/main/java/com/naxa/core/security/KioskoAuthenticationGate.kt")
        vault = read("core/shared/src/main/java/com/naxa/core/security/KioskoAuthSessionVault.kt")
        self.assertLess(client.index('"/rest/v1/rpc/register_current_device"'), client.index('"/rest/v1/rpc/kiosko_sms_import_watermark"'))
        self.assertIn("smsImportSinceEpochMs", client)
        self.assertIn("refreshSmsImportWatermark", client)
        self.assertIn("sms_import_since_epoch_ms", vault)
        self.assertIn("smsImportSinceEpochMs = resumeSmsSinceEpochMs", gate)
        self.assertIn("smsImportSinceEpochMs = outlet.smsImportSinceEpochMs", gate)
        self.assertIn("refreshSmsImportWatermark(", gate)
        self.assertIn("maxOf(session.smsImportSinceEpochMs, currentWatermark)", gate)

    def test_server_watermark_is_advanced_from_server_receipts_not_client_cursor(self):
        migration = read("supabase/migrations/20261107170000_kiosko_prompt_15_device_recovery.sql")
        contract = read("supabase/tests/20261107170000_kiosko_prompt_15_device_recovery_contract.sql")
        self.assertIn("last_sms_sync_at timestamptz", migration)
        self.assertIn("AFTER INSERT ON public.sync_receipts", migration)
        self.assertIn("NEW.outcome NOT IN ('accepted','conflict')", migration)
        self.assertIn("v_received_at_epoch_ms", migration)
        self.assertIn("public.sync_documents_kiosko", migration)
        self.assertIn("kiosko_sms_import_watermark", migration)
        self.assertIn("private.current_user_record_id()", migration)
        self.assertIn("devices_kiosko_sms_watermark_idx", contract)
        self.assertIn("kiosko_sms_sync_watermark_from_receipt", contract)

    def test_accounting_opening_and_ledger_are_recovered_with_server_records(self):
        repository = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt")
        self.assertIn('entityType = "accounting_opening"', repository)
        self.assertIn('"sms_transaction" -> {', repository)
        self.assertIn("entityType = entityType", repository)
        self.assertIn("queueAccountingOpening", repository)
        self.assertIn("commercial_phone", repository)
        self.assertIn("restoreSynchronizedDocuments", repository)
        self.assertIn("dao.insertLedgerEntries(entries)", repository)
        self.assertIn("historyImportedThroughEpochMs = session.smsImportSinceEpochMs", repository)

    def test_paginated_recovery_endpoint_is_scoped_to_registered_kiosko_outlet(self):
        endpoint = read("supabase/functions/kiosko-sms-recovery/index.ts")
        client = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsRecoveryClient.kt")
        gate = read("core/shared/src/main/java/com/naxa/core/security/KioskoAuthenticationGate.kt")
        self.assertIn('appCode !== "kiosko"', endpoint)
        self.assertIn("auth_session_id", endpoint)
        self.assertIn('device.organization_id', endpoint)
        self.assertIn('device.outlet_id', endpoint)
        self.assertIn('entity_type', endpoint)
        self.assertIn('accounting_opening', endpoint)
        self.assertIn("has_more", endpoint)
        self.assertIn("serverRecoveryCursor", client)
        self.assertIn("recoverAll(resumedSession, repository)", gate)
        self.assertIn("restoreSynchronizedDocuments", client)

    def test_same_sms_event_replay_is_not_misclassified_as_provider_id_fraud(self):
        dedupe_migration = read("supabase/migrations/20261107180000_kiosko_same_sms_event_cross_device_dedupe.sql")
        dedupe_contract = read("supabase/tests/20261107180000_kiosko_cross_device_dedupe_contract.sql")
        edge = read("supabase/functions/sync-batch/index.ts")
        self.assertIn("NEW.client_mutation_id=v_first_document_id", dedupe_migration)
        self.assertIn("duplicate_event_replay", dedupe_migration)
        self.assertIn("DUPLICATE_TRANSACTION_ID_FRAUD", dedupe_migration)
        self.assertIn("acceptedSmsEventReplays", edge)
        self.assertIn("duplicate_event_replay: true", edge)
        self.assertIn("cross-device SMS event dedupe contract passes", dedupe_contract)

    def test_owner_is_notified_for_each_new_device_and_replacement_is_not_duplicated(self):
        migration = read("supabase/migrations/20261107170000_kiosko_prompt_15_device_recovery.sql")
        self.assertIn("kiosko_new_device_owner_notice", migration)
        self.assertIn("device_new_registered_body", migration)
        self.assertIn("'owner','mother_account','org_admin'", migration)
        self.assertIn("DEVICE_LIMIT_OLDEST_REVOKED", migration)
        self.assertIn("d.revoked_at=NEW.created_at", migration)
        french = read("core/shared/src/main/res/values/strings.xml")
        english = read("core/shared/src/main/res/values-en/strings.xml")
        self.assertIn('name="device_new_registered_body"', french)
        self.assertIn('name="device_new_registered_body"', english)

    def test_import_missing_sms_action_is_visible_in_kiosko_setup(self):
        screen = read("core/shared/src/main/java/com/naxa/core/sms/KioskoSmsAccountingSetupSection.kt")
        self.assertIn("Importer les SMS manquants", screen)
        self.assertIn("session.smsImportSinceEpochMs > 0L", screen)
        self.assertIn("importExistingMessages(session)", screen)


if __name__ == "__main__":
    unittest.main(verbosity=2)
