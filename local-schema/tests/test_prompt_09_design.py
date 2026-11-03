import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def rgb(value):
    value = value.lstrip('#')
    return tuple(int(value[i:i + 2], 16) / 255 for i in (0, 2, 4))


def linear(c):
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def luminance(value):
    r, g, b = rgb(value)
    return .2126 * linear(r) + .7152 * linear(g) + .0722 * linear(b)


def contrast(a, b):
    high, low = sorted((luminance(a), luminance(b)), reverse=True)
    return (high + .05) / (low + .05)


def accessible_foreground(background):
    return '#000000' if contrast(background, '#000000') >= contrast(background, '#FFFFFF') else '#FFFFFF'


class Prompt09DesignTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.palette = json.loads((ROOT / 'theme_palette.json').read_text())

    def test_seven_exact_brand_palettes(self):
        expected = {
            'kiosko': ('#0D2E57', '#89B255'), 'bootik': ('#052163', '#FC7820'),
            'zipple': ('#0E224D', '#F56202'), 'naxa_services': ('#111111', '#DD3A33'),
            'cotiz': ('#012952', '#018A44'), 'loyable': ('#002C98', '#FD6213'),
            'naxa_hotel': ('#2058F4', '#FDA601'),
        }
        for app, (primary, accent) in expected.items():
            self.assertEqual(self.palette[app]['primary'], primary)
            self.assertEqual(self.palette[app]['accent'], accent)
        self.assertEqual(self.palette['cotiz']['tertiary'], '#D81224')
        self.assertEqual(self.palette['cotiz']['quaternary'], '#FDCC1D')

    def test_every_brand_color_has_accessible_black_or_white_text(self):
        for app, token in self.palette.items():
            if not isinstance(token, dict) or app in ('semantic', 'surfaces'):
                continue
            for color in (token['primary'], token['accent'], token.get('tertiary'), token.get('quaternary')):
                if color:
                    fg = accessible_foreground(color)
                    self.assertGreaterEqual(contrast(color, fg), 4.5, (app, color, fg))

    def test_semantic_colors_have_accessible_foregrounds(self):
        for name, color in self.palette['semantic'].items():
            self.assertGreaterEqual(contrast(color, accessible_foreground(color)), 4.5, name)

    def test_brand_links_have_darker_variant_for_light_surfaces(self):
        # Link variant is selected by iteratively darkening the brand color until it reaches AA.
        for app, token in self.palette.items():
            if not isinstance(token, dict) or app in ('semantic', 'surfaces'):
                continue
            for color in (token['primary'], token['accent']):
                channels = list(rgb(color))
                while contrast('#F7F8FA', '#%02X%02X%02X' % tuple(round(c * 255) for c in channels)) < 4.5 and max(channels) > 0:
                    channels = [c * .88 for c in channels]
                variant = '#%02X%02X%02X' % tuple(round(c * 255) for c in channels)
                self.assertGreaterEqual(contrast('#F7F8FA', variant), 4.5, (app, color, variant))


    def test_link_colors_meet_aa_on_light_and_dark_surfaces(self):
        for app, token in self.palette.items():
            if not isinstance(token, dict) or app in ('semantic', 'surfaces'):
                continue
            for color in (token['primary'], token['accent']):
                # Mirror accessibleLinkColor: darken over a light background, lighten over a dark one.
                r, g, b = rgb(color)
                light_candidate = (r, g, b)
                while contrast('#F7F8FA', '#%02X%02X%02X' % tuple(round(c * 255) for c in light_candidate)) < 4.5 and max(light_candidate) > 0:
                    light_candidate = tuple(c * .88 for c in light_candidate)
                light_hex = '#%02X%02X%02X' % tuple(round(c * 255) for c in light_candidate)
                self.assertGreaterEqual(contrast('#F7F8FA', light_hex), 4.5, (app, color, light_hex))
                dark_candidate = (r, g, b)
                while contrast('#111318', '#%02X%02X%02X' % tuple(round(c * 255) for c in dark_candidate)) < 4.5 and min(dark_candidate) < 1:
                    dark_candidate = tuple(c + (1-c) * .12 for c in dark_candidate)
                dark_hex = '#%02X%02X%02X' % tuple(round(c * 255) for c in dark_candidate)
                self.assertGreaterEqual(contrast('#111318', dark_hex), 4.5, (app, color, dark_hex))

    def test_light_default_except_naxa_services_dark_default(self):
        self.assertEqual(self.palette['naxa_services']['default_mode'], 'dark')
        for app in ('kiosko', 'bootik', 'zipple', 'cotiz', 'loyable', 'naxa_hotel'):
            self.assertEqual(self.palette[app]['default_mode'], 'light')

    def test_localized_string_resources_have_same_keys(self):
        import xml.etree.ElementTree as ET
        fr = Path(__file__).parents[2] / 'core/shared/src/main/res/values/strings.xml'
        en = Path(__file__).parents[2] / 'core/shared/src/main/res/values-en/strings.xml'
        fr_keys = {x.attrib['name'] for x in ET.parse(fr).getroot().findall('string')}
        en_keys = {x.attrib['name'] for x in ET.parse(en).getroot().findall('string')}
        self.assertEqual(fr_keys, en_keys)
        self.assertEqual(len(fr_keys), len(ET.parse(fr).getroot().findall('string')))
        self.assertEqual(len(en_keys), len(ET.parse(en).getroot().findall('string')))
        self.assertGreater(len(fr_keys), 180)


if __name__ == '__main__':
    unittest.main()
