import io
import json
import unittest
import zipfile
from unittest.mock import patch
import test_confidence as fixture_module
from test_confidence import NOW
from test_quality import corpus
import production as p

class ProductionTest(unittest.TestCase):
    def setUp(self):
        fixture=fixture_module.ConfidenceTest(); fixture.setUp(); self.addCleanup(fixture.doCleanups); self.f=fixture
        self.policy=dict(protected=[],shared=[],exceptions={'advertising':[],'security':[]},independence_attested=True,representativeness_attested=True,initial_candidate=True,review_reference='synthetic only')
        self.val=corpus([('bad.test','positive'),('good.test','negative')]); self.dev=corpus([('dev.test','negative')])
    def run_production(self,selection=b'domain,category\nbad.test,sdk\n'):
        return p.produce(self.f.db,'advertising',selection,self.val,self.dev,self.policy,self.f.psl,self.f.ph,NOW)
    def qualify(self):
        for n in (1,2): self.f.record(self.f.source(n,family='advertising',category='sdk'))
    def test_real_quality_refusal(self):
        self.qualify(); m,b=self.run_production(); self.assertFalse(m['candidate_ready']); self.assertEqual(m['rejected'],[])
        with zipfile.ZipFile(io.BytesIO(b)) as z: self.assertNotIn('candidate.txt',z.namelist())
    def test_c0_refused_even_when_quality_passes(self):
        with patch.object(p.q,'evaluate',return_value={'quality_candidate':True}):
            m,b=self.run_production(); self.assertFalse(m['candidate_ready']); self.assertEqual(m['rejected'][0]['level'],'C0')
    def test_success_and_determinism(self):
        self.qualify()
        with patch.object(p.q,'evaluate',return_value={'quality_candidate':True}):
            m,b=self.run_production(); m2,b2=self.run_production(b'domain,category\nBAD.TEST,sdk\nbad.test,sdk\n')
        self.assertEqual(b,b2); self.assertTrue(m['candidate_ready']); self.assertFalse(m['admissible']); self.assertEqual(m['signature'],'forbidden')
        with zipfile.ZipFile(io.BytesIO(b)) as z:
            self.assertEqual(z.read('candidate.txt'),b'bad.test\n'); self.assertEqual(p.r.digest(z.read('candidate.txt')),m['body_sha256']); self.assertEqual(p.r.digest(z.read('evidence.json')),m['evidence_sha256'])
    def test_invalid_category(self):
        with self.assertRaises(ValueError): self.run_production(b'domain,category\nbad.test,phishing\n')
    def test_empty(self):
        with self.assertRaises(ValueError): self.run_production(b'domain,category\n')
    def test_invalid_domain(self):
        with self.assertRaises(ValueError): self.run_production(b'domain,category\n*.bad.test,sdk\n')
    def test_capacity(self):
        with patch.object(p.q.Q,'limit_for_family',return_value=1):
            with self.assertRaises(ValueError): self.run_production(b'domain,category\nbad.test,sdk\nother.test,sdk\n')
    def test_disabled_source(self):
        self.qualify(); p.r.disable(self.f.db,'s2',NOW)
        with patch.object(p.q,'evaluate',return_value={'quality_candidate':True}):
            m,_=self.run_production(); self.assertEqual(m['rejected'][0]['level'],'C2')
    def test_no_silent_removal(self):
        self.qualify()
        with patch.object(p.q,'evaluate',return_value={'quality_candidate':True}):
            m,b=self.run_production(b'domain,category\nbad.test,sdk\nother.test,sdk\n'); self.assertEqual(m['domains'],2); self.assertFalse(m['candidate_ready'])
