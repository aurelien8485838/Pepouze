import csv
import io
from pathlib import Path
import sys
import tempfile
import unittest
import zipfile
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import quality as q

AT='2026-12-07T12:00:00Z'
def corpus(entries):
    out=io.StringIO(); w=csv.writer(out); w.writerow(q.FIELDS)
    for i,(name,label,*extra) in enumerate(entries):
        w.writerow([name,label,extra[0] if extra else 'op'+name.replace('.','-'), 'source'+name.replace('.','-'), 'ad-network' if label=='positive' else 'legitimate', AT,extra[1] if len(extra)>1 else '0'])
    return out.getvalue().encode()

class QualityTest(unittest.TestCase):
    def setUp(self):
        t=tempfile.TemporaryDirectory(); self.addCleanup(t.cleanup)
        self.psl=Path(t.name)/'psl.zip'
        with zipfile.ZipFile(self.psl,'w') as z: z.writestr('test',b'\x00test\n\x00co.test\n\x01host.test\n\x01*.shared.test\n\x01!safe.shared.test\n')
        self.sha=q.r.digest(self.psl.read_bytes())
        self.policy=dict(protected=[],shared=[],exceptions={'advertising':[],'security':[]},independence_attested=True,representativeness_attested=True,initial_candidate=True,review_reference='synthetic only')
        self.dev=corpus([('dev.test','negative')]); self.val=corpus([('a.test','positive'),('b.test','negative')]); self.candidate=b'a.test\n'
    def evaluate(self,previous=None): return q.evaluate('advertising',self.candidate,self.val,self.dev,self.policy,self.psl,self.sha,AT,previous)
    def test_exact_zero(self):
        self.assertAlmostEqual(q.metric(0,30000,.0001,True)['bound95'],1-.05**(1/30000),places=10)
        self.assertTrue(q.metric(0,30000,.0001,True)['passed'])
        self.assertFalse(q.metric(0,29900,.0001,True)['passed'])
    def test_mixed_exact(self):
        self.assertAlmostEqual(q.lower(5,10),.222441101,places=8)
    def test_empty_denominator(self): self.assertIsNone(q.metric(0,0,.99)['bound95'])
    def test_small_sample(self):
        result=self.evaluate(); self.assertEqual(result['confusion'],dict(tp=1,fp=0,tn=1,fn=0)); self.assertFalse(result['quality_candidate'])
    def test_success_still_locked(self):
        names=[(f'a{i}.test','positive') for i in range(300)]; negatives=[(f'b{i}.test','negative') for i in range(3000)]
        self.val=corpus(names+negatives); self.candidate=''.join(n+'\n' for n,_ in names).encode()
        x=self.evaluate(); self.assertTrue(x['quality_candidate']); self.assertFalse(x['admissible']); self.assertEqual(x['publication'],'forbidden')
    def test_critical(self):
        self.val=corpus([('a.test','negative','opx','1')]); self.assertEqual(self.evaluate()['critical_false_positives'],['a.test'])
    def test_protected_descendant(self):
        self.policy['protected']=['sub.a.test']; self.assertEqual(self.evaluate()['conflicts']['protected'],['a.test'])
    def test_protected_ancestor(self):
        self.candidate=b'sub.a.test\n'; self.policy['protected']=['a.test']; self.assertTrue(self.evaluate()['conflicts']['protected'])
    def test_shared(self):
        self.policy['shared']=['a.test']; self.assertTrue(self.evaluate()['conflicts']['shared_roots'])
        self.candidate=b'tenant.a.test\n'; self.assertFalse(self.evaluate()['conflicts']['shared_roots'])
    def test_psl(self): self.candidate=b'host.test\n'; self.assertTrue(self.evaluate()['conflicts']['psl'])
    def test_family_exception(self):
        self.policy['exceptions']['security']=['a.test']; self.assertFalse(self.evaluate()['conflicts']['family_exceptions'])
        self.policy['exceptions']['advertising']=['a.test']; self.assertTrue(self.evaluate()['conflicts']['family_exceptions'])
    def test_overlap(self):
        self.dev=corpus([('sub.a.test','negative')]); result=self.evaluate(); self.assertFalse(result['gates']['independence_candidate']); self.assertIsNone(result['metrics']['precision']['bound95'])
    def test_repeated_group(self):
        self.val=corpus([('a.test','positive','same'),('b.test','negative','same')]); self.assertFalse(self.evaluate()['gates']['independence_candidate'])
    def test_sibling_overlap(self):
        self.dev=corpus([('x.a.test','negative')]); self.val=corpus([('y.a.test','positive')]); self.assertTrue(self.evaluate()['overlap']['domain_group'])
    def test_duplicate(self):
        self.val=corpus([('a.test','positive'),('A.test','negative')]); self.assertRaises(ValueError,self.evaluate)
    def test_previous(self):
        self.policy['initial_candidate']=False; self.assertFalse(self.evaluate()['gates']['comparison_available']); x=self.evaluate(b'b.test\n'); self.assertEqual(len(x['comparison']['changes']),2)
    def test_attestation(self):
        self.policy['representativeness_attested']=False; self.assertFalse(self.evaluate()['gates']['representativeness_attested'])
    def test_digest(self): self.assertRaises(ValueError,q.checked,self.psl,'0'*64,100000)
    def test_duplicate_candidate(self): self.candidate=b'a.test\nA.test\n'; self.assertRaises(ValueError,self.evaluate)
    def test_false_negative(self):
        self.candidate=b'c.test\n'; self.assertEqual(self.evaluate()['confusion']['fn'],1)
    def test_security_thresholds(self):
        self.assertEqual(q.LIMITS['security'],(.999,.0001,.95)); self.assertFalse(q.metric(0,3000,.0001,True)['passed'])

    def test_scoped_exact_does_not_block_child(self):
        self.candidate=q.SCOPED_HEADER+b'e:a.test\ns:b.test\n'
        self.val=corpus([('sub.a.test','negative'),('sub.b.test','positive')])
        self.assertEqual(self.evaluate()['confusion'],dict(tp=1,fp=0,tn=1,fn=0))

    def test_scope_change_comparison(self):
        self.candidate=q.SCOPED_HEADER+b'e:a.test\n'
        self.val=corpus([('sub.a.test','negative')]); self.policy['initial_candidate']=False
        result=self.evaluate(b'a.test\n')
        self.assertEqual(result['comparison']['changes'][0]['after'],False)
        self.assertEqual(result['comparison']['added_exact'],1)

    def test_scoped_reject_invalid(self):
        for body in (b'e:A.test\n',b'e:a.test',b'x:a.test\n',b'e:a.test\ne:a.test\n',b''):
            with self.subTest(body=body):
                self.assertRaises(ValueError,q.parse_candidate,'advertising',q.SCOPED_HEADER+body)
        self.assertRaises(ValueError,q.parse_candidate,'security',q.SCOPED_HEADER+b'e:a.test\n')
