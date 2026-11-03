"""Static integration contracts for themes and locale across all seven Android app modules."""
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
APP_ENTRY_POINTS = {
    "kiosko": ("app/src/main/java/com/kiosko/MainActivity.kt", "kiosko"),
    "bootik": ("apps/bootik/src/main/java/com/naxa/bootik/MainActivity.kt", "bootik"),
    "zipple": ("apps/zipple/src/main/java/com/naxa/zipple/MainActivity.kt", "zipple"),
    "naxa_services": ("apps/naxa-services/src/main/java/com/naxa/services/MainActivity.kt", "naxa_services"),
    "cotiz": ("apps/cotiz/src/main/java/com/naxa/cotiz/MainActivity.kt", "cotiz"),
    "loyable": ("apps/loyable/src/main/java/com/naxa/loyable/MainActivity.kt", "loyable"),
    "naxa_hotel": ("apps/naxa-hotel/src/main/java/com/naxa/hotel/MainActivity.kt", "naxa_hotel"),
}


class Prompt09AppIntegrationTests(unittest.TestCase):
    def test_each_app_entry_point_uses_shared_themed_root(self):
        for app, (relative_path, app_key) in APP_ENTRY_POINTS.items():
            source = (ROOT / relative_path).read_text()
            self.assertIn("ProductAppRoot", source, app)
            self.assertIn(f'appKey = "{app_key}"', source, app)
            self.assertIn("setContent", source, app)

    def test_shared_root_applies_palette_locale_and_saved_appearance(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/ui/ProductAppRoot.kt").read_text()
        self.assertIn("ProductTheme(appKey = appKey, darkTheme = darkMode)", source)
        self.assertIn("LocalizedAppContent(languageTag = language)", source)
        self.assertIn("FirstLaunchLanguageScreen", source)
        self.assertIn("LanguageSettingsSection", source)
        self.assertIn("AppAppearanceRepository.save", source)

    def test_language_defaults_to_device_locale_until_user_selects(self):
        repo = (ROOT / "core/shared/src/main/java/com/naxa/core/ui/localization/AppLocaleRepository.kt").read_text()
        root = (ROOT / "core/shared/src/main/java/com/naxa/core/ui/ProductAppRoot.kt").read_text()
        self.assertIn("fun hasExplicitChoice", repo)
        self.assertIn("Locale.getDefault().language", repo)
        self.assertIn("!hasChosenLanguage", root)
        self.assertIn("AppLocaleRepository.save", (ROOT / "core/shared/src/main/java/com/naxa/core/ui/localization/LanguageSelectionScreen.kt").read_text())

    def test_each_application_module_depends_on_shared_core(self):
        modules = ["app"] + [f"apps/{name}" for name in ("bootik", "zipple", "naxa-services", "cotiz", "loyable", "naxa-hotel")]
        for module in modules:
            gradle = (ROOT / module / "build.gradle.kts").read_text()
            self.assertIn('implementation(project(":core:shared"))', gradle, module)

    def test_resource_xml_is_valid_and_language_keys_match(self):
        fr = ROOT / "core/shared/src/main/res/values/strings.xml"
        en = ROOT / "core/shared/src/main/res/values-en/strings.xml"
        fr_root, en_root = ET.parse(fr).getroot(), ET.parse(en).getroot()
        fr_keys = [item.attrib["name"] for item in fr_root.findall("string")]
        en_keys = [item.attrib["name"] for item in en_root.findall("string")]
        self.assertEqual(set(fr_keys), set(en_keys))
        self.assertEqual(len(fr_keys), len(set(fr_keys)))
        self.assertEqual(len(en_keys), len(set(en_keys)))
        for key in ("subscription_offer_label", "subscription_offer_welcome", "subscription_offer_referral", "subscription_offer_promo", "local_export_failed"):
            self.assertIn(key, fr_keys)
            self.assertIn(key, en_keys)

    def test_shared_core_contains_required_export_fileprovider_paths(self):
        manifest = ET.parse(ROOT / "core/shared/src/main/AndroidManifest.xml").getroot()
        providers = manifest.findall("./application/provider")
        self.assertTrue(any(provider.attrib.get("{http://schemas.android.com/apk/res/android}name") == "androidx.core.content.FileProvider" for provider in providers))
        paths = ROOT / "core/shared/src/main/res/xml/kiosko_export_paths.xml"
        self.assertTrue(paths.is_file())
        ET.parse(paths)


    def test_embedded_fonts_are_referenced_by_the_compose_theme(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/ui/theme/ProductTheme.kt").read_text()
        self.assertIn("Font(R.font.montserrat_regular", source)
        self.assertIn("Font(R.font.nunito_regular", source)
        self.assertIn("Font(R.font.poppins_regular", source)
        self.assertIn("displayLarge = defaults.displayLarge.copy(fontFamily = montserrat)", source)
        self.assertIn("titleMedium = defaults.titleMedium.copy(fontFamily = poppins)", source)
        self.assertIn("bodyLarge = defaults.bodyLarge.copy(fontFamily = poppins)", source)
        self.assertIn("bodyMedium = defaults.bodyMedium.copy(fontFamily = nunito)", source)

    def test_xaf_and_business_date_formatters_are_localized(self):
        source = (ROOT / "core/shared/src/main/java/com/naxa/core/ui/localization/AppLocaleRepository.kt").read_text()
        self.assertIn("NumberFormat.getIntegerInstance(locale)", source)
        self.assertIn("+ \" F\"", source)
        self.assertIn('ZoneId.of("Africa/Douala")', source)
        self.assertIn("DateTimeFormatter.ofLocalizedDate", source)


if __name__ == "__main__":
    unittest.main()
