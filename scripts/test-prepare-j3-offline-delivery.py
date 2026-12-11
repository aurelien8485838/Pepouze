#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import subprocess
import tempfile
import unittest
from types import SimpleNamespace
import json

spec=importlib.util.spec_from_file_location("delivery",Path(__file__).with_name("prepare-j3-offline-delivery.py"))
m=importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

class DeliveryTest(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root=Path(tmp.name)
        psl=root/"psl"
        psl.write_text("// ===BEGIN ICANN DOMAINS===\ncom\n*.ck\n// ===END ICANN DOMAINS===\n// ===BEGIN PRIVATE DOMAINS===\nexample.net\n// ===END PRIVATE DOMAINS===\n")
        feed=root/"body"
        feed.write_bytes(b"pepouz:ads:scope:v1\ne:ads.example.com\n")
        private=root/"private.pem"
        public=root/"public.pem"
        subprocess.run(["openssl","genpkey","-algorithm","RSA","-pkeyopt","rsa_keygen_bits:2048","-out",str(private)],check=True,capture_output=True)
        subprocess.run(["openssl","pkey","-in",str(private),"-pubout","-out",str(public)],check=True,capture_output=True)
        self.a=SimpleNamespace(feed=feed,private_key=private,public_key=public,psl=psl,output=root/"delivery",
          source="synthetic",body_sha256=m.sha(feed),public_key_sha256=m.sha(public),psl_sha256=m.sha(psl),
          body_url="https://feeds.example.org/body",manifest_url="https://feeds.example.org/manifest",sequence=2,floor=1,valid_days=3)
    def test_valid(self):
        r=m.prepare(self.a)
        self.assertFalse(r["operational_approval"])
        self.assertFalse(r["publication_authorized"])
        self.assertEqual(len(r["assets_sha256"]),3)
        for n,d in r["assets_sha256"].items():
            self.assertEqual(m.sha(self.a.output/"distribution"/n),d)
            self.assertEqual(m.sha(self.a.output/"android-review"/"assets"/n),d)
        self.assertFalse(any("private" in p.name for p in self.a.output.rglob("*")))
        self.assertEqual(json.loads((self.a.output/"delivery-review.json").read_text()),r)
        with self.assertRaises(ValueError): m.prepare(self.a)
    def test_bad_floor(self):
        self.a.floor=2
        with self.assertRaises(ValueError): m.prepare(self.a)
        self.assertFalse(self.a.output.exists())
    def test_bad_pin(self):
        self.a.body_sha256="0"*64
        with self.assertRaises(subprocess.CalledProcessError): m.prepare(self.a)
        self.assertFalse(self.a.output.exists())
    def test_ads_thirty_days(self):
        self.a.valid_days=30
        self.assertEqual(m.prepare(self.a)['sequence'],2)
    def test_bad_expiry(self):
        self.a.valid_days=31
        with self.assertRaises(ValueError): m.prepare(self.a)
        self.assertFalse(self.a.output.exists())
if __name__=="__main__": unittest.main(verbosity=2)
