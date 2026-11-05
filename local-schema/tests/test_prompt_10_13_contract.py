from __future__ import annotations
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


class Prompt10AdminContractTests(unittest.TestCase):
    def test_admin_console_requires_aal2_and_global_admin(self):
        source = read("supabase/functions/admin-console/index.ts")
        self.assertIn('claims.aal!=="aal2"', source)
        self.assertIn('r.roles?.code==="platform_admin"', source)
        self.assertIn("ADMIN_ORIGIN_NOT_ALLOWED", source)

    def test_admin_web_has_totp_pwa_and_bilingual_resources(self):
        html = read("admin-web/index.html")
        js = read("admin-web/src/admin.js")
        manifest = json.loads(read("admin-web/manifest.webmanifest"))
        fr = json.loads(read("admin-web/i18n/fr.json"))
        en = json.loads(read("admin-web/i18n/en.json"))
        self.assertIn('id="totp-code"', html)
        self.assertIn('id="language-toggle"', html)
        self.assertIn("mfa.challenge", js)
        self.assertIn("mfa.verify", js)
        self.assertIn('currentLevel!=="aal2"', js)
        self.assertIn("manifest.webmanifest", html)
        self.assertEqual(set(fr), set(en))
        refs = set(re.findall(r'data-i18n(?:-aria|-placeholder)?="([^"]+)"', html))
        refs |= set(re.findall(r'tr\("([^"$]+)"\)', js))
        self.assertFalse(refs - set(fr), f"Missing translations: {sorted(refs - set(fr))}")
        self.assertEqual(len(manifest["icons"]), 2)
        self.assertIn("i18n/fr.json", read("admin-web/sw.js"))
        self.assertIn("error.invalid_plan_value", fr)
        self.assertIn("error.invalid_plan_value", en)
        self.assertNotIn("Montant/durée invalide.", js)

    def test_dashboard_has_six_database_aggregates_and_frontend_cards(self):
        migration = read("supabase/migrations/20261102150000_prompt_10_admin_console.sql")
        edge = read("supabase/functions/admin-console/index.ts")
        js = read("admin-web/src/admin.js")
        keys = ["active_clients", "month_revenue_xaf", "active_trials", "expiring_7_days", "pending_payments", "month_churn"]
        for key in keys:
            self.assertIn(f"'{key}'", migration)
            self.assertIn(key, js)
        self.assertIn('admin.rpc("admin_dashboard_metrics"', edge)
        self.assertIn("admin_dashboard_metrics", migration)

    def test_public_admin_gift_wrapper_is_security_invoker(self):
        migration = read("supabase/migrations/20261102150000_prompt_10_admin_console.sql")
        wrapper = migration.split("CREATE OR REPLACE FUNCTION public.admin_gift_subscription_months", 1)[1]
        wrapper = wrapper.split("REVOKE ALL ON FUNCTION public.admin_gift_subscription_months", 1)[0]
        self.assertIn("SECURITY INVOKER", wrapper.upper())
        self.assertNotIn("SECURITY DEFINER", wrapper.upper())

    def test_payment_review_and_client_mutations_are_audited_and_atomic(self):
        migration = read("supabase/migrations/20261102150000_prompt_10_admin_console.sql")
        edge = read("supabase/functions/admin-console/index.ts")
        self.assertIn("payment_matches", migration)
        self.assertIn("payment.validated", migration)
        self.assertIn("payment.rejected", migration)
        self.assertIn("admin_client_subscription_action", migration)
        self.assertIn('admin.rpc("admin_client_subscription_action"', edge)
        self.assertIn("admin_subscription_gifts", migration)
        self.assertIn("'active_trials', (SELECT count(*)", migration)
        self.assertIn("s.expires_at > v_now", migration)
        self.assertIn('admin.from("client_outlets")', edge)
        self.assertIn('userClient.functions.invoke("admin-provision-account"', edge)
        self.assertIn('admin.rpc("admin_save_promo_code"', edge)
        self.assertIn("private.admin_save_promo_code", migration)
        self.assertIn("promo_code.saved", migration)
        self.assertIn("ANNUAL_GIFT_LIMIT_EXCEEDED", migration)
        self.assertIn("reserved_months+v_budget.consumed_months+p_months>3", migration)

    def test_client_creation_preserves_admin_session_and_does_not_send_sms(self):
        edge = read("supabase/functions/admin-provision-account/index.ts")
        frontend = read("admin-web/src/admin.js")
        self.assertIn('aal !== "aal2"', edge)
        self.assertIn('caller.rpc("can_provision_account"', edge)
        self.assertIn('"finalize_client_account"', edge)
        self.assertIn('"HAND_TO_USER_SECURELY_NO_SMS"', edge)
        self.assertIn('supabase.functions.invoke("admin-provision-account"', frontend)
        self.assertNotIn("sendSms", edge)
        self.assertNotIn("send_sms", edge)


class Prompt11ApkAndExportTests(unittest.TestCase):
    def test_server_rejects_unknown_signature_and_old_versions_before_sync(self):
        source = read("supabase/functions/sync-batch/index.ts")
        self.assertIn("BUILD_ATTESTATION_REQUIRED", source)
        self.assertIn("UNKNOWN_APK_SIGNATURE", source)
        self.assertIn("MINIMUM_VERSION_REQUIRED", source)
        self.assertIn("APK_VERSION_CERTIFICATE_MISMATCH", source)
        self.assertIn("BUILD_POLICY_INCIDENT_LOG_FAILED", source)
        self.assertIn('action==="signature_incidents"', read("supabase/functions/admin-console/index.ts"))
        migration = read("supabase/migrations/20261102160000_prompt_11_apk_security_exports.sql")
        self.assertIn("private.admin_register_signed_release", migration)
        self.assertIn("public.admin_register_signed_release", migration)
        self.assertIn("RELEASE_VERSION_MUST_INCREASE", migration)
        self.assertEqual(migration.count("CREATE OR REPLACE FUNCTION private.admin_review_payment"), 0,
                         "Prompt 0.11 must not overwrite the audited Prompt 0.10 payment-review RPC")
        self.assertIn("admin.rpc(\"admin_register_signed_release\"", read("supabase/functions/admin-console/index.ts"))
        self.assertIn('id="signature-incidents"', read("admin-web/index.html"))
        self.assertLess(source.index("app_signature_incidents"), source.index("apply_sync_batch"))
        self.assertIn("apk_signature_sha256", read("core/shared/src/main/java/com/naxa/core/offline/OfflineSyncWorker.kt"))

    def test_release_builds_require_external_private_keystore_and_r8(self):
        script = read("scripts/build-private-apks.sh")
        self.assertIn("KIOSKO_KEYSTORE_FILE", script)
        self.assertIn("Refusing a keystore inside the repository", script)
        for module in [ROOT / "app/build.gradle.kts", *sorted((ROOT / "apps").glob("*/build.gradle.kts"))]:
            text = module.read_text(encoding="utf-8")
            self.assertIn("isMinifyEnabled = true", text, module.as_posix())
            self.assertIn("isShrinkResources = true", text, module.as_posix())
            self.assertIn("Private release signing is not configured", text, module.as_posix())
        self.assertIn("deux sauvegardes", read("docs/KEYSTORE_OPERATIONS_0.11.md").lower())

    def test_all_seven_apps_have_public_backend_build_config_and_attestation(self):
        mapping = {
            "app": "kiosko", "bootik": "bootik", "zipple": "zipple", "naxa-services": "naxa_services",
            "cotiz": "cotiz", "loyable": "loyable", "naxa-hotel": "naxa_hotel",
        }
        for module, app_key in mapping.items():
            base = ROOT / ("app" if module == "app" else f"apps/{module}")
            gradle = (base / "build.gradle.kts").read_text(encoding="utf-8")
            activity = next((base / "src/main/java").rglob("MainActivity.kt")).read_text(encoding="utf-8")
            self.assertIn("SUPABASE_URL", gradle)
            self.assertIn("SUPABASE_PUBLISHABLE_KEY", gradle)
            self.assertIn(f'appKey = "{app_key}"', activity)
            self.assertIn("currentVersionCode", activity)
        attestation = read("core/shared/src/main/java/com/naxa/core/security/AndroidBuildAttestation.kt")
        self.assertIn("GET_SIGNING_CERTIFICATES", attestation)
        self.assertIn("SHA-256", attestation)

    def test_export_provenance_and_whatsapp_share_helper(self):
        xlsx = read("core/shared/src/main/java/com/naxa/core/exports/XlsxExportWriter.kt")
        pdf = read("core/shared/src/main/java/com/naxa/core/exports/AndroidPdfExportWriter.kt")
        share = read("core/shared/src/main/java/com/naxa/core/exports/ShareExport.kt")
        stamp = read("core/shared/src/main/java/com/naxa/core/exports/ExportStamp.kt")
        self.assertIn("stamp.footer(language)", xlsx)
        self.assertGreaterEqual(pdf.count("drawFooter()"), 2)
        self.assertIn("FileProvider.getUriForFile", pdf)
        self.assertIn("Intent.ACTION_SEND", share)
        self.assertIn("application/pdf", share)
        self.assertIn("Africa/Douala", stamp)


class Prompt12LocalAiTests(unittest.TestCase):
    def test_local_engine_supports_forecast_anomaly_weighted_score_and_coach(self):
        source = read("core/shared/src/main/java/com/naxa/core/ai/LocalInsightEngine.kt")
        for token in ["forecastDepletion", "seasonalByWeekday", "detectAnomalies", "HealthWeights", "healthScore", "dailyCoach", "explanation"]:
            self.assertIn(token, source)

    def test_ai_user_facing_copy_is_resource_backed_and_bilingual(self):
        import xml.etree.ElementTree as ET
        fr = ET.fromstring(read("core/shared/src/main/res/values/strings.xml"))
        en = ET.fromstring(read("core/shared/src/main/res/values-en/strings.xml"))
        fr_keys = {item.attrib["name"] for item in fr.findall("string") if item.attrib["name"].startswith(("assistant_", "insight_"))}
        en_keys = {item.attrib["name"] for item in en.findall("string") if item.attrib["name"].startswith(("assistant_", "insight_"))}
        self.assertEqual(fr_keys, en_keys)
        engine = read("core/shared/src/main/java/com/naxa/core/ai/LocalInsightEngine.kt")
        self.assertNotIn("La consommation récente", engine)
        self.assertNotIn("Stock actuel :", engine)
        self.assertIn("LocalInsightPanel", read("core/shared/src/main/java/com/naxa/core/ai/LocalInsightPanel.kt"))

    def test_seven_product_adapters_and_offline_questions_exist(self):
        source = read("core/shared/src/main/java/com/naxa/core/ai/ProductMetricAdapters.kt")
        catalog = read("core/shared/src/main/java/com/naxa/core/ai/OfflineQuestionCatalog.kt")
        answer = read("core/shared/src/main/java/com/naxa/core/ai/OfflineQuestionAnswerer.kt")
        self.assertEqual(source.count('StandardProductMetricAdapter("'), 7)
        self.assertIn("OfflineQuestionCatalog", answer)
        self.assertIn("requiresHumanConfirmation:Boolean=true", answer)
        self.assertIn('"sales_today"', catalog)
        self.assertIn('"stock_risk"', catalog)

    def test_ai_api_only_accepts_anonymous_numeric_allowlist(self):
        kotlin = read("core/shared/src/main/java/com/naxa/core/ai/AssistantPayloadSanitizer.kt")
        edge = read("supabase/functions/ai-insights/index.ts")
        client = read("core/shared/src/main/java/com/naxa/core/ai/AssistantApiClient.kt")
        self.assertIn("daily_sales_xaf", kotlin)
        self.assertIn("phone|telephone|email|name|client|customer|sms|message|otp|pin|token|password|address|device|user", kotlin)
        self.assertIn("typeof metrics[k]!==\"number\"", edge)
        self.assertIn("requires_human_confirmation:true", edge)
        self.assertIn("AI_PROVIDER_MUST_USE_HTTPS", edge)
        self.assertIn("AssistantPayloadSanitizer.sanitize", client)
        self.assertIn("number.isFinite()", kotlin)
        self.assertIn("Number.isFinite(metrics[k])", edge)
        self.assertIn("https://", client)

    def test_voice_is_french_or_english_and_result_requires_confirmation(self):
        voice = read("core/shared/src/main/java/com/naxa/core/ai/AndroidVoiceQuestionInput.kt")
        screen = read("core/shared/src/main/java/com/naxa/core/ai/LocalAssistantScreen.kt")
        fr = read("core/shared/src/main/res/values/strings.xml")
        en = read("core/shared/src/main/res/values-en/strings.xml")
        self.assertIn('"fr-CM" else "en-US"', voice)
        self.assertIn("requiresConfirmation(): Boolean = true", voice)
        self.assertIn("assistant_confirmation_required", fr)
        self.assertIn("assistant_confirmation_required", en)
        self.assertIn("OfflineQuestionAnswerer.answer", screen)
        self.assertIn("LocalAssistantScreen", screen)
        self.assertNotRegex(screen, r"\.insert\(|\.update\(")


class Prompt13DistributionTests(unittest.TestCase):
    def test_manifest_contains_exactly_seven_apps_and_real_logo_files(self):
        manifest = json.loads(read("distribution/manifest.json"))
        self.assertEqual(len(manifest["apps"]), 7)
        for app in manifest["apps"]:
            self.assertTrue((ROOT / "distribution/assets" / app["logo"]).is_file())
            self.assertIsNone(app["apk_sha256"])
            self.assertIsNone(app["certificate_sha256"])
            self.assertIsNone(app["download_url"])

    def test_local_generator_outputs_bilingual_page_and_guides(self):
        source = read("scripts/generate-download-page.py")
        page = read("distribution/site/index.html")
        js = read("distribution/site/site.js")
        self.assertIn("exactly the seven Kiosko apps", source)
        self.assertEqual(page.count('class="app-card"'), 7)
        self.assertIn("guide-samsung.svg", page)
        self.assertIn("guide-xiaomi.svg", page)
        self.assertIn("guide-transsion.svg", page)
        self.assertIn('en:{', js)
        self.assertIn('fr:{', js)
        self.assertIn("APK not published", js)

    def test_each_android_entry_point_checks_remote_update_on_start(self):
        product_root = read("core/shared/src/main/java/com/naxa/core/ui/ProductAppRoot.kt")
        checker = read("core/shared/src/main/java/com/naxa/core/distribution/RemoteAppVersionChecker.kt")
        function = read("supabase/functions/app-version-check/index.ts")
        config = read("supabase/config.toml")
        self.assertIn("LaunchedEffect(appKey, currentVersionCode, supabaseUrl, publishableKey)", product_root)
        self.assertIn("RemoteAppVersionChecker", product_root)
        self.assertIn("update_required", function)
        self.assertIn("RELEASE_METADATA_INCOMPLETE", function)
        self.assertIn("checkWithCache", checker)
        self.assertIn('"app_versions"', function)
        self.assertIn("[functions.app-version-check]", config)
        self.assertIn("verify_jwt = false", config)
        self.assertIn("apk_signature_sha256", checker)
        self.assertIn("AndroidBuildAttestation.from(context)", checker)
        self.assertIn("APK_VERSION_CERTIFICATE_MISMATCH", function)
        self.assertIn("UNKNOWN_APK_SIGNATURE", function)

    def test_offline_assistant_is_reachable_from_every_shared_app_shell(self):
        product_root = read("core/shared/src/main/java/com/naxa/core/ui/ProductAppRoot.kt")
        self.assertIn("LocalAssistantScreen(appKey = appKey, metrics = emptyMap(), languageTag = language)", product_root)
        self.assertIn("assistant_metrics_not_connected", product_root)
        fr = read("core/shared/src/main/res/values/strings.xml")
        en = read("core/shared/src/main/res/values-en/strings.xml")
        self.assertIn('name="assistant_metrics_not_connected"', fr)
        self.assertIn('name="assistant_metrics_not_connected"', en)


if __name__ == "__main__":
    unittest.main()
