import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class Prompt06ArtifactContractTests(unittest.TestCase):
    def test_fr_en_notification_resources_have_exact_key_parity(self):
        fr = ET.parse(ROOT / "core/shared/src/main/res/values/strings.xml").getroot()
        en = ET.parse(ROOT / "core/shared/src/main/res/values-en/strings.xml").getroot()
        fr_keys = {node.attrib["name"] for node in fr.findall("string")}
        en_keys = {node.attrib["name"] for node in en.findall("string")}
        self.assertEqual(fr_keys, en_keys)
        required = {
            "notification_channel_critical", "notification_channel_operations", "notification_channel_subscription",
            "notification_channel_information", "notification_channel_ai", "notification_health_title",
            "notification_center_title", "notification_preferences_title", "setup_xiaomi_1", "setup_huawei_1",
        }
        self.assertTrue(required.issubset(fr_keys))

    def test_room_db_has_backward_migration_and_notification_entities(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt").read_text()
        self.assertIn("version = 11", source)
        self.assertIn("MIGRATION_1_2", source)
        self.assertIn("MIGRATION_2_3", source)
        self.assertIn("local_notifications", source)
        self.assertIn("alert_threshold_state", source)
        migration_registration = source.split(".addMigrations(", 1)[1].split(".build()", 1)[0]
        for migration in ("MIGRATION_1_2", "MIGRATION_2_3", "MIGRATION_3_4", "MIGRATION_4_5", "MIGRATION_5_6", "MIGRATION_6_7", "MIGRATION_7_8", "MIGRATION_8_9", "MIGRATION_9_10", "MIGRATION_10_11"):
            with self.subTest(migration=migration):
                self.assertIn(migration, migration_registration)

    def test_android_channels_cover_all_five_prompt_categories(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/LocalNotificationPublisher.kt").read_text()
        for channel in ("CRITICAL", "OPERATIONS", "SUBSCRIPTION", "INFORMATION", "AI_COACHING"):
            self.assertIn(channel, source)
        self.assertIn("createNotificationChannels", source)

    def test_fcm_client_uses_data_only_and_registers_rotated_token(self):
        service = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/KioskoFirebaseMessagingService.kt").read_text()
        registrar = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationNetwork.kt").read_text()
        self.assertIn("onNewToken", service)
        self.assertIn("onMessageReceived", service)
        self.assertIn("fcm-token-register", registrar)
        setup_state = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationSetupState.kt").read_text()
        self.assertIn("shouldShowWizard", setup_state)
        self.assertIn("markCompleted", setup_state)
        self.assertIn("fcm-token-revoke", registrar)

    def test_server_fcm_dispatch_is_high_priority_and_keeps_secret_server_side(self):
        source = (ROOT / "supabase/functions/_shared/fcm.ts").read_text()
        dispatch = (ROOT / "supabase/functions/notification-dispatch/index.ts").read_text()
        self.assertIn('priority: "HIGH"', source)
        self.assertIn("FCM_SERVICE_ACCOUNT_JSON", source)
        self.assertNotIn("BEGIN PRIVATE KEY", dispatch)
        self.assertIn("service_role", (ROOT / "supabase/migrations/20261102120000_prompt_06_notifications.sql").read_text())

    def test_dispatch_suppresses_quiet_hours_except_critical_and_filters_payload(self):
        source = (ROOT / "supabase/functions/notification-dispatch/index.ts").read_text()
        self.assertIn("notification.is_critical", source)
        self.assertIn("quietHoursEnd", source)
        self.assertIn("critical", source)
        self.assertIn("deliberately minimal", source)
        self.assertNotIn("safePayload(notification.payload)", source)

    def test_edge_functions_are_session_bound_and_never_accept_arbitrary_device(self):
        auth = (ROOT / "supabase/functions/_shared/notification_auth.ts").read_text()
        self.assertIn("auth.getUser()", auth)
        self.assertIn("auth_session_id", auth)
        self.assertIn("revoked_at", auth)
        self.assertIn("deleted_at", auth)

    def test_whatsapp_preparation_does_not_send_or_include_contact_numbers(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/WhatsAppPreparedMessage.kt").read_text()
        self.assertIn("Intent.ACTION_VIEW", source)
        self.assertIn("WhatsAppMessageSecurity.requireSafe", source)
        self.assertIn("WhatsAppLinkBuilder.build", source)
        self.assertNotIn("tel:", source)
        self.assertIn("wa.me", (ROOT / "core/shared/src/main/java/com/naxa/core/briefing/WhatsAppTemplateEngine.kt").read_text())

    def test_migration_is_ordered_after_prompt_05_and_closes_delivery_table(self):
        migration = ROOT / "supabase/migrations/20261102120000_prompt_06_notifications.sql"
        self.assertTrue(migration.exists())
        source = migration.read_text()
        self.assertIn("CREATE TABLE IF NOT EXISTS public.notification_deliveries", source)
        self.assertIn("ENABLE ROW LEVEL SECURITY", source)
        self.assertIn("REVOKE ALL", source)
        self.assertIn("GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE public.notification_deliveries TO service_role", source.replace("\n", " "))
        self.assertNotIn("GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.notification_deliveries TO authenticated", source)
        previous = ROOT / "supabase/migrations/20261102110000_prompt_05_offline_sync.sql"
        # Git checkouts do not preserve reliable filesystem mtimes; use the ordered migration versions.
        self.assertLess(previous.name, migration.name)

    def test_receipts_advance_monotonically_in_atomic_database_function(self):
        migration = (ROOT / "supabase/migrations/20261102120000_prompt_06_notifications.sql").read_text()
        endpoint = (ROOT / "supabase/functions/notification-receipt/index.ts").read_text()
        self.assertIn("public.advance_notification_receipt", migration)
        self.assertIn("SECURITY INVOKER", migration)
        self.assertIn("GRANT EXECUTE ON FUNCTION public.advance_notification_receipt", migration)
        self.assertIn('admin.rpc("advance_notification_receipt"', endpoint)
        self.assertNotIn(".upsert({", endpoint)

    def test_room_preference_merge_is_transactional_and_protects_local_edits(self):
        dao = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationDao.kt").read_text()
        entity = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationEntities.kt").read_text()
        self.assertIn("@Transaction\n    fun applyServerPreference", dao)
        self.assertIn("current?.pendingSync == true", dao)
        self.assertIn("updatedAt: Long", dao)
        self.assertIn("updated_at INTEGER NOT NULL", (ROOT / "core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt").read_text())
        self.assertIn("val updatedAt: Long", entity)

    def test_notification_dispatch_uses_per_device_atomic_leases(self):
        migration = (ROOT / "supabase/migrations/20261102120000_prompt_06_notifications.sql").read_text()
        dispatch = (ROOT / "supabase/functions/notification-dispatch/index.ts").read_text()
        self.assertIn("'processing'", migration)
        self.assertIn("lease_until", migration)
        self.assertIn('state: "processing"', dispatch)
        self.assertIn('claim.select("id")', dispatch)
        self.assertIn('DELIVERY_CLAIM_FAILED', dispatch)
        self.assertIn('state", "processing"', dispatch)

    def test_server_dispatch_has_explicit_internal_auth(self):
        source = (ROOT / "supabase/functions/notification-dispatch/index.ts").read_text()
        self.assertIn("INTERNAL_SERVICE_AUTH_REQUIRED", source)
        self.assertIn("authorization !== `Bearer ${service}`", source)

    def test_token_and_preference_requeues_do_not_steal_active_dispatch_leases(self):
        register = (ROOT / "supabase/functions/fcm-token-register/index.ts").read_text()
        preference = (ROOT / "supabase/functions/notification-preference-save/index.ts").read_text()
        dispatch = (ROOT / "supabase/functions/notification-dispatch/index.ts").read_text()
        self.assertIn('previous?.state === "processing" && previous.lease_until', register)
        self.assertIn('previous?.state === "processing" && previous.lease_until', preference)
        self.assertIn('previous.state === "processing" && previous.lease_until', dispatch)
        self.assertIn('if (previous.state === "queued") update = update.eq("state", "queued")', dispatch)
        self.assertIn('lease_until.lte.${now},lease_until.is.null', dispatch)

    def test_notification_insert_queues_registered_device_deliveries(self):
        migration = (ROOT / "supabase/migrations/20261102120000_prompt_06_notifications.sql").read_text()
        self.assertIn("notifications_queue_device_deliveries", migration)
        self.assertIn("AFTER INSERT ON public.notifications", migration)
        self.assertIn("ON CONFLICT (notification_id, device_id) DO NOTHING", migration)

    def test_fcm_cold_start_has_generic_local_notification_fallback(self):
        service = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/KioskoFirebaseMessagingService.kt").read_text()
        self.assertIn("LocalNotificationPublisher(applicationContext).post(event)", service)
        self.assertIn('eventKey = data["event_key"] ?: notificationId', service)

    def test_inbox_sync_does_not_republish_historical_alerts(self):
        repository = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationRepository.kt").read_text()
        block = repository.split("suspend fun syncInbox", 1)[1].split("suspend fun inbox", 1)[0]
        self.assertNotIn("publisher.post", block)
        self.assertNotIn("receive(it", block)
        self.assertIn("promoteOrMergeByEventKey", block)

    def test_inbox_sync_retries_missing_per_device_receipts(self):
        repository = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationRepository.kt").read_text()
        inbox = (ROOT / "supabase/functions/notification-inbox/index.ts").read_text()
        self.assertIn('event.remoteDeliveryState == "queued" || event.remoteDeliveryState == "sent"', repository)
        self.assertIn("notification_deliveries", inbox)
        self.assertIn("delivery_state", inbox)

    def test_preferences_are_saved_server_side_with_session_scope(self):
        endpoint = (ROOT / "supabase/functions/notification-preference-save/index.ts").read_text()
        self.assertIn("activeSessionDevice", endpoint)
        self.assertIn("CRITICAL_ALERTS_CANNOT_BE_DISABLED", endpoint)
        self.assertIn("notification_preferences", endpoint)
        network = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationNetwork.kt").read_text()
        self.assertIn("notification-preference-save", network)
        self.assertIn("suspend fun syncPreferences", network)

    def test_first_run_gate_is_exposed_and_marks_wizard_complete(self):
        screen = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationHealthScreen.kt").read_text()
        self.assertIn("NotificationFirstRunGate", screen)
        self.assertIn("NotificationSetupState.markCompleted(context)", screen)
        wizard = screen.split("fun NotificationSetupWizard", 1)[1].split("/** Place this gate", 1)[0]
        self.assertIn("permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)", wizard)

    def test_quiet_hours_editor_validates_hhmm_and_calls_save(self):
        screen = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationPreferencesScreen.kt").read_text()
        self.assertIn("notification_quiet_hours_start", screen)
        self.assertIn("notification_quiet_hours_end", screen)
        self.assertIn("timePattern.matches(start)", screen)
        self.assertIn("onQuietHoursSave", screen)

    def test_preference_sync_uses_server_endpoint_and_preserves_local_offline_rows(self):
        endpoint = (ROOT / "supabase/functions/notification-preference-save/index.ts").read_text()
        network = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationNetwork.kt").read_text()
        dao = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationDao.kt").read_text()
        self.assertIn("notification-preference-save", network)
        self.assertIn("applyServerPreference", dao)
        self.assertIn("pending_sync", dao)
        self.assertIn("updated_at", endpoint)
        self.assertIn("PREFERENCE_DISABLED", endpoint)

    def test_server_preferences_override_global_defaults_and_respect_app_scope(self):
        inbox = (ROOT / "supabase/functions/notification-inbox/index.ts").read_text()
        network = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationNetwork.kt").read_text()
        self.assertIn("preferences: preferences.data", inbox)
        self.assertIn('row.optString("app") == appKey', network)
        self.assertIn('Instant.parse(it).toEpochMilli()', network)

    def test_all_seven_apps_only_apply_google_services_when_real_config_exists(self):
        apps = [
            "app", "apps/bootik", "apps/zipple", "apps/naxa-services",
            "apps/cotiz", "apps/loyable", "apps/naxa-hotel",
        ]
        for app in apps:
            source = (ROOT / app / "build.gradle.kts").read_text()
            self.assertIn('file("google-services.json").exists()', source, app)
            self.assertIn('com.google.gms.google-services', source, app)

    def test_receipt_endpoint_enforces_notification_application_scope(self):
        source = (ROOT / "supabase/functions/notification-receipt/index.ts").read_text()
        self.assertIn("notification.app !== null && notification.app !== device.app", source)
        self.assertIn("NOTIFICATION_APP_SCOPE_MISMATCH", source)

    def test_fcm_service_account_token_uri_is_pinned_to_google_oauth(self):
        source = (ROOT / "supabase/functions/_shared/fcm.ts").read_text()
        self.assertIn('tokenUri !== "https://oauth2.googleapis.com/token"', source)
        self.assertIn("FCM_INVALID_TOKEN_URI", source)

    def test_logout_fails_closed_when_fcm_revocation_cannot_authenticate(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/notifications/NotificationNetwork.kt").read_text()
        self.assertIn("AUTH_TOKEN_REQUIRED_TO_REVOKE_FCM", source)
        self.assertIn("NOTIFICATION_RUNTIME_NOT_INSTALLED", source)
        self.assertIn("revokeFcmTokenBeforeLogout", source)

    def test_shared_manifest_declares_network_and_notification_permissions(self):
        source = (ROOT / "core/shared/src/main/AndroidManifest.xml").read_text()
        for permission in ("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.POST_NOTIFICATIONS"):
            self.assertIn(permission, source)

    def test_supabase_local_config_disables_open_signup_and_configures_dispatch(self):
        source = (ROOT / "supabase/config.toml").read_text()
        self.assertIn("enable_signup = false", source)
        self.assertIn("[functions.notification-dispatch]", source)
        self.assertIn("verify_jwt = false", source)


if __name__ == "__main__":
    unittest.main()
