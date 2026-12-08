import unittest
import test_quality as fixtures
from test_quality import corpus, AT
import corpus_preflight as p

class PreflightTest(unittest.TestCase):
    setUp=fixtures.QualityTest.setUp
    def preflight(self):
        return p.preflight('advertising',self.val,self.dev,self.psl,self.sha,AT)
    def test_preflight_shortfall(self):
        x=self.preflight()
        self.assertEqual(x['best_case_shortfall'],dict(precision=298,fpr=2994,recall=28))
        self.assertFalse(x['structural_preflight_passed'])
    def test_preflight_large_but_never_admitted(self):
        self.val=corpus([(f'a{i}.test','positive') for i in range(300)]+[(f'b{i}.test','negative') for i in range(3000)])
        x=self.preflight()
        self.assertTrue(x['structural_preflight_passed'])
        self.assertFalse(x['qualified'])
        self.assertFalse(x['independence_attested'])
        self.assertFalse(x['admissible'])
    def test_preflight_related_domains(self):
        self.dev=corpus([('sub.a.test','negative')])
        self.assertFalse(self.preflight()['checks']['group_disjoint'])
    def test_preflight_stale(self):
        self.val=self.val.replace(AT.encode(),b'2026-11-07T12:00:00Z')
        self.assertFalse(self.preflight()['checks']['current_positive_labels'])
