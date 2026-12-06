#!/usr/bin/env python3
"""Candidate-only source policy. Historical production tests remain unchanged."""
import importlib.util
import unittest
from pathlib import Path
spec = importlib.util.spec_from_file_location('production_privacy', Path(__file__).with_name('test-android-privacy.py'))
policy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(policy)

class ExperimentalPrivacy(policy.PrivacyPolicy):
    def test_security_rules_production_guard_and_shared_generation(self):
        rules = (policy.JAVA/'Rules.java').read_text()
        vpn = (policy.JAVA/'DnsVpn.java').read_text()
        audit = (policy.JAVA/'TestCenterActivity.java').read_text()
        bootstrap = (policy.JAVA/'ExperimentalFeedBootstrap.java').read_text()
        self.assertIn('private static volatile RuleRuntime runtime=new RuleRuntime();', rules)
        self.assertEqual(rules.count('new RuleRuntime('), 1)
        self.assertEqual(rules.count('ExperimentalFeedBootstrap.create('), 1)
        self.assertEqual(rules.count('runtime.replaceBase('), 1)
        self.assertEqual(rules.count('next.replaceBase('), 1)
        self.assertLess(rules.index('next.replaceBase('), rules.index('runtime=next;'))
        self.assertIn('return runtime.current();', rules)
        self.assertIn('()->Rules.current().generation()', vpn)
        self.assertIn('DnsPolicy.resolveCurrent(query,Rules::current', vpn)
        self.assertNotIn('Rules.snapshot', vpn+audit)
        self.assertIn('rules.protectionText()', audit)
        self.assertIn('policy::current', (policy.JAVA/'SelfTest.java').read_text())
        self.assertIn('https://experimental.invalid/feed', bootstrap)
        self.assertIn('if(!ENDPOINT.equals(url))', bootstrap)
        self.assertIn('if(store.floor()==0)', bootstrap)
        for forbidden in ('Net.get(', 'openConnection(', 'PrivateKey', 'Log.'):
            self.assertNotIn(forbidden, bootstrap)

    def test_experimental_build_isolation(self):
        gradle = (policy.ROOT/'app/build.gradle').read_text()
        ci = (policy.ROOT/'.github/workflows/android.yml').read_text()
        self.assertIn("applicationId 'fr.bloquepub.app.experimental'", gradle)
        self.assertIn("providers.gradleProperty('pepouzExperimental').orNull != 'true'", gradle)
        self.assertIn("|| System.getenv('BP_KEYSTORE')", gradle)
        self.assertIn('branches: [codex/experimental-dns-21f23]', ci)
        self.assertIn("if: github.ref == 'refs/heads/codex/experimental-dns-21f23'", ci)
        self.assertIn('if: ${{ false }}', ci)
        self.assertIn('name: Pepouze-test-experimental-dns', ci)
        self.assertIn('bash scripts/test-experimental-feed.sh', ci)
        self.assertEqual({p.name for p in (policy.MAIN/'assets').glob('experimental-*')}, {'experimental-domains.txt','experimental-manifest.txt','experimental-public.der'})

if __name__ == '__main__':
    unittest.main(verbosity=2)
