import importlib.util
from pathlib import Path
import unittest
spec=importlib.util.spec_from_file_location("probe",Path(__file__).with_name("run-j3-physical-probes.py"))
m=importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
class Verdict(unittest.TestCase):
    def records(self):
        return ["I/PepouzVpnProbe( 123): PASS "+" ".join(x) for x in sorted(m.EXPECTED)]
    def test_complete(self):
        self.assertEqual(m.verdict("\n".join(self.records()+["I/PepouzVpnProbe( 123): PEPOUZ_VPN_PACKETS_PASS"])),(True,24))
    def test_missing(self):
        self.assertEqual(m.verdict("\n".join(self.records()[1:]+["PEPOUZ_VPN_PACKETS_PASS"])),(False,23))
    def test_duplicate(self):
        r=self.records()
        self.assertEqual(m.verdict("\n".join(r+[r[0],"PEPOUZ_VPN_PACKETS_PASS"])),(False,24))
    def test_failure(self):
        self.assertEqual(m.verdict("\n".join(self.records()+["PEPOUZ_VPN_PACKETS_PASS","PEPOUZ_VPN_PACKETS_FAIL"])),(False,24))
    def test_latency(self):
        rows=["I/PepouzVpnProbe( 123): LATENCY_US "+" ".join(x)+" 1250" for x in sorted(m.EXPECTED)]
        report=m.latency("\n".join(rows))
        self.assertEqual(len(report["local_ads"]["samples_us"]),16)
        self.assertEqual(report["legitimate"]["median_us"],1250)
        self.assertEqual(report["security_demo"]["max_us"],1250)
        self.assertIsNone(m.latency("\n".join(rows[1:])))
        self.assertIsNone(m.latency("\n".join(rows+[rows[0]])))
    def test_no_terminal(self):
        self.assertEqual(m.verdict("\n".join(self.records())),(False,24))
if __name__=="__main__":unittest.main(verbosity=2)
