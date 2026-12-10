#!/usr/bin/env python3
"""Offline regression tests for physical-device evidence collection."""
import importlib.util
import pathlib
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("collector", pathlib.Path(__file__).with_name("collect-j3-device.py"))
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

HASH = "a" * 64
PKG = m.PACKAGES[1]


class CollectorTests(unittest.TestCase):
    def test_pss_formats(self):
        self.assertEqual(m.pss("TOTAL PSS: 12345"), 12345)
        self.assertEqual(m.pss("  TOTAL  45678  9  8"), 45678)

    def test_missing_pss(self):
        with self.assertRaises(RuntimeError):
            m.pss("unavailable")

    def test_emulator_rejected(self):
        with patch.object(m, "adb", side_effect=["device", "1"]):
            with self.assertRaisesRegex(RuntimeError, "Emulator"):
                m.require_physical()

    def test_disconnected_rejected(self):
        with patch.object(m, "adb", return_value="offline"):
            with self.assertRaises(RuntimeError):
                m.require_physical()

    def test_apk_hash(self):
        with patch.object(m, "adb", side_effect=["package:/data/app/base.apk", HASH + "  /data/app/base.apk"]):
            self.assertEqual(m.installed_apk_hash(PKG), HASH)

    def test_split_or_unsafe_path_rejected(self):
        for value in ("package:/data/app/base.apk\npackage:/data/app/split.apk", "package:/data/app/;bad/base.apk"):
            with patch.object(m, "adb", return_value=value):
                with self.assertRaises(RuntimeError):
                    m.installed_apk_hash(PKG)

    def test_invalid_hash_output(self):
        with patch.object(m, "adb", side_effect=["package:/data/app/base.apk", "invalid"]):
            with self.assertRaises(RuntimeError):
                m.installed_apk_hash(PKG)

    def test_collect(self):
        with patch.object(m, "require_physical"), patch.object(m, "installed_apk_hash", return_value=HASH), patch.object(m, "adb", side_effect=["35", "arm64-v8a", " versionCode=42", "123", "TOTAL PSS: 20000", "123", "TOTAL PSS: 25000"]), patch.object(m.time, "sleep"):
            report = m.collect(PKG, 2, 1, HASH)
        self.assertEqual(report["pss_max_kib"], 25000)
        self.assertEqual(report["apk_sha256"], HASH)
        self.assertEqual(report["status"], "OBSERVATIONS_ONLY")
        self.assertIn("battery impact", report["unverified"])

    def test_wrong_apk(self):
        with patch.object(m, "require_physical"), patch.object(m, "adb", side_effect=["35", "arm64-v8a", " versionCode=42"]), patch.object(m, "installed_apk_hash", return_value="b" * 64):
            with self.assertRaisesRegex(RuntimeError, "does not match"):
                m.collect(PKG, 1, 1, HASH)

    def test_changed_apk(self):
        with patch.object(m, "require_physical"), patch.object(m, "adb", side_effect=["35", "arm64-v8a", " versionCode=42", "123", "TOTAL PSS: 20000"]), patch.object(m, "installed_apk_hash", side_effect=[HASH, "b" * 64]):
            with self.assertRaisesRegex(RuntimeError, "changed"):
                m.collect(PKG, 1, 1, HASH)


if __name__ == "__main__":
    unittest.main(verbosity=2)
