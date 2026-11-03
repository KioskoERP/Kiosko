"""Offline checks for Prompt 0.9 font assets and build-time Poppins provisioning."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FONT_DIR = ROOT / "core/shared/src/main/res/font"
LICENSE = ROOT / "fonts/licenses/OFL-1.1.txt"
FONT_README = ROOT / "fonts/README.md"
THEME = ROOT / "core/shared/src/main/java/com/naxa/core/ui/theme/ProductTheme.kt"
SHARED_GRADLE = ROOT / "core/shared/build.gradle.kts"
EXPECTED_POPPINS_GIT_BLOB = "0bda228ade88b0bb5aac7da2c881d0c3f64d0817"


class Prompt09FontAssetTests(unittest.TestCase):
    def test_bundled_montserrat_and_nunito_are_real_opentype_fonts(self):
        from fontTools.ttLib import TTFont

        expected = {
            "montserrat_regular.otf": "Montserrat",
            "nunito_regular.otf": "Nunito",
        }
        for filename, family in expected.items():
            path = FONT_DIR / filename
            self.assertTrue(path.is_file(), filename)
            font = TTFont(path)
            names = {record.toUnicode() for record in font["name"].names}
            self.assertIn(family, names, (filename, family))
            self.assertGreater(len(font.getBestCmap()), 500, filename)

    def test_license_notice_covers_all_three_prompt_families(self):
        text = LICENSE.read_text(encoding="utf-8")
        self.assertIn("SIL OPEN FONT LICENSE Version 1.1", text)
        for copyright_name in ("Montserrat", "Poppins", "Nunito"):
            self.assertIn(copyright_name, text)

    def test_poppins_is_pinned_generated_android_resource(self):
        gradle = SHARED_GRADLE.read_text(encoding="utf-8")
        theme = THEME.read_text(encoding="utf-8")
        readme = FONT_README.read_text(encoding="utf-8")

        self.assertIn("fetchPrompt09Poppins", gradle)
        self.assertIn(EXPECTED_POPPINS_GIT_BLOB, gradle)
        self.assertIn("raw.githubusercontent.com/google/fonts", gradle)
        self.assertIn('tasks.named("preBuild").configure', gradle)
        self.assertIn('it.dir("res")', gradle)
        self.assertIn("R.font.poppins_regular", theme)
        self.assertIn("fontFamily = poppins", theme)
        self.assertIn("pendant la compilation", readme)
        self.assertIn("jamais au lancement", readme)
        self.assertIn("aucun besoin réseau", readme)

    def test_no_runtime_download_is_added_to_application_code(self):
        source = ROOT / "core/shared/src/main/java"
        for path in source.rglob("*.kt"):
            content = path.read_text(encoding="utf-8")
            self.assertNotIn("fonts.googleapis.com", content, str(path))
            self.assertNotIn("raw.githubusercontent.com", content, str(path))


if __name__ == "__main__":
    unittest.main()
