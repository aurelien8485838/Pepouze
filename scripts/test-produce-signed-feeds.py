#!/usr/bin/env python3
"""21f79 tests of produce-signed-feeds.py with synthetic sources, a tiny reviewed suffix list and
a throwaway delegated key. Output verified by the existing verify-security-distribution.py."""
import hashlib, importlib.util, json, subprocess, sys, tempfile, unittest
from pathlib import Path
HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('verify', HERE / 'verify-security-distribution.py')
verify = importlib.util.module_from_spec(spec); spec.loader.exec_module(verify)
NOW = 1_800_000_000_000


class Produce(unittest.TestCase):
    def setUp(self):
        self.t = Path(tempfile.mkdtemp())
        self.psl = self.t / 'psl.txt'; self.psl.write_text('// ===BEGIN ICANN DOMAINS===\ncom\nexample\nco.uk\ntest\n*.ck\n// ===END ICANN DOMAINS===\n// ===BEGIN PRIVATE DOMAINS===\nblogspot.com\n// ===END PRIVATE DOMAINS===\n')
        self.psl_sha = hashlib.sha256(self.psl.read_bytes()).hexdigest()
        self.key = self.t / 'online.pem'; self.pub = self.t / 'online.pub.pem'
        subprocess.run(['openssl', 'genpkey', '-algorithm', 'RSA', '-pkeyopt', 'rsa_keygen_bits:2048', '-out', str(self.key)], check=True, capture_output=True)
        subprocess.run(['openssl', 'pkey', '-in', str(self.key), '-pubout', '-out', str(self.pub)], check=True, capture_output=True)
        self.der = subprocess.run(['openssl', 'pkey', '-pubin', '-in', str(self.pub), '-outform', 'DER'], check=True, capture_output=True).stdout
        self.site = self.t / 'site'; self.state = self.t / 'state.json'
        self.hosts = self.t / 'adaway.txt'; self.dns = self.t / 'hagezi.txt'

    def write(self, n, extra_dns=''):
        self.hosts.write_text('127.0.0.1 localhost\n' + ''.join(f'0.0.0.0 ads{i}.example\n' for i in range(n)))
        self.dns.write_text('# comment\n||tracker.test^\nco.uk\n@@||ads0.example^\n' + extra_dns)

    def run_tool(self, now=NOW, **kw):
        args = [sys.executable, str(HERE / 'produce-signed-feeds.py'), '--family', 'advertising', '--source-id', 'pepouz-advertising',
                '--input', f'adaway={self.hosts}=hosts', '--input', f'hagezi={self.dns}=dns', '--psl', str(self.psl), '--psl-sha256', self.psl_sha,
                '--delegated-key', str(self.key), '--site', str(self.site), '--state', str(self.state), '--min-domains', str(kw.get('min', 5)), '--now-ms', str(now)]
        p = subprocess.run(args, capture_output=True, text=True)
        return p.returncode, json.loads(p.stdout.strip().splitlines()[-1])

    def test_publish_verify_sequence_and_gates(self):
        self.write(40)
        code, r = self.run_tool()
        self.assertEqual((code, r['result'], r['sequence']), (0, 'published', 1))
        self.assertEqual(r['public_suffix_entries_removed'], 1)      # co.uk dropped, never a suffix block
        self.assertEqual(r['exempted'], 1)                           # ads0.example allowed
        body = (self.site / 'advertising-domains.txt').read_bytes()
        self.assertNotIn(b'co.uk\n', body); self.assertNotIn(b'ads0.example', body); self.assertIn(b'tracker.test\n', body)
        m = verify.verify(self.site / 'advertising-manifest.txt', self.site / 'advertising-domains.txt', self.pub, 'pepouz-advertising', 0, NOW + 1,
                          hashlib.sha256(self.pub.read_bytes()).hexdigest(), "advertising")
        self.assertTrue(m)
        # Unchanged input and fresh expiry: no new sequence.
        code, r = self.run_tool(now=NOW + 3600_000)
        self.assertEqual((code, r['result']), (3, 'unchanged'))
        # Same input near expiry: re-signed with a higher sequence.
        code, r = self.run_tool(now=NOW + 60 * 3600_000)
        self.assertEqual((code, r['sequence']), (0, 2))
        # Excessive churn refused; previous published pair untouched.
        before = (self.site / 'advertising-manifest.txt').read_bytes()
        self.write(10)
        code, r = self.run_tool(now=NOW + 61 * 3600_000)
        self.assertEqual((code, r['result']), (1, 'refused')); self.assertIn('churn', r['reason'])
        self.assertEqual((self.site / 'advertising-manifest.txt').read_bytes(), before)
        self.assertEqual(json.loads(self.state.read_text())['advertising']['sequence'], 2)

    def test_minimum_unsupported_and_partial_overlap(self):
        self.write(2)
        code, r = self.run_tool(min=50)
        self.assertEqual(code, 1); self.assertIn('size gate', r['reason'])
        self.write(40, extra_dns='/regex/\n')
        code, r = self.run_tool()
        self.assertEqual(code, 1); self.assertIn('unsupported', r['reason'])
        self.write(40, extra_dns='||parent.example^\n@@||child.parent.example^\n')
        code, r = self.run_tool()
        self.assertEqual(code, 1); self.assertIn('partial exception', r['reason'])
        self.assertFalse((self.site / 'advertising-manifest.txt').exists())


if __name__ == '__main__':
    unittest.main(verbosity=2)
