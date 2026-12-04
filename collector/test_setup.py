"""Checks for the new-purifier report. Run:  python -m unittest discover collector"""
import json
import unittest
import urllib.parse

import setup

CFG = {"root": "438M", "serial": "AB1-EU-XYZ123", "host": "192.168.1.50", "pw": "secret", "model": "TP09"}


class ReportTest(unittest.TestCase):
    def test_hides_serial_ip_and_password(self):
        msgs = {"CURRENT-STATE": {"msg": "CURRENT-STATE", "serial": "AB1-EU-XYZ123",
                                  "product-state": {"note": "at 192.168.1.50"}, "list": ["AB1-EU-XYZ123"]}}
        text = json.dumps(setup.build_report(CFG, msgs))
        for private in ("AB1-EU-XYZ123", "192.168.1.50", "secret"):
            self.assertNotIn(private, text)
        self.assertIn("<hidden>", text)
        self.assertIn("438M", text)

    def test_supported_flag(self):
        self.assertFalse(setup.build_report(CFG, {})["supported"])
        self.assertTrue(setup.build_report({**CFG, "root": "358K"}, {})["supported"])

    def test_short_report_goes_into_the_link(self):
        report = setup.build_report(CFG, {"CURRENT-STATE": {"msg": "CURRENT-STATE"}})
        url, complete = setup.report_url(report)
        self.assertTrue(complete)
        q = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        self.assertEqual(q["template"], ["new_purifier.yml"])
        self.assertEqual(json.loads(q["report"][0]), report)

    def test_long_report_falls_back_to_pasting(self):
        report = setup.build_report(CFG, {"BIG": {"msg": "BIG", "x": "y" * 9000}})
        url, complete = setup.report_url(report)
        self.assertFalse(complete)
        self.assertLessEqual(len(url), setup.MAX_URL)
        self.assertIn("product_type=438M", url)


if __name__ == "__main__":
    unittest.main()


class LatLonTest(unittest.TestCase):
    def test_parse(self):
        self.assertEqual(setup.parse_latlon("52.23, 21.01"), (52.23, 21.01))
        self.assertEqual(setup.parse_latlon("-33.9 151.2"), (-33.9, 151.2))
        for bad in ("", "abc", "52.23", "95, 10", "1, 2, 3"):
            self.assertIsNone(setup.parse_latlon(bad), bad)
