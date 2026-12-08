import unittest
from math import comb
from finite_frame_research import bound, upper_errors_zero

class FiniteFrameResearchTest(unittest.TestCase):
    def test_exhaustive_small_frames(self):
        for N in range(1, 41):
            for n in range(1,N+1):
                expected=max(k for k in range(N-n+1) if 20*comb(N-k,n)>=comb(N,n))
                self.assertEqual(upper_errors_zero(N,n),expected)
    def test_census(self):
        self.assertEqual(upper_errors_zero(100,100),0)
    def test_boundary(self):
        self.assertEqual(upper_errors_zero(20,1),19)
    def test_reject(self):
        for N,n in [(0,0),(10,0),(10,11),(True,1),(200001,1)]:
            with self.assertRaises(ValueError): upper_errors_zero(N,n)
        with self.assertRaises(ValueError): bound(100,50,1)
    def test_never_admits(self):
        self.assertFalse(bound(100,100,0)['admissible'])

if __name__ == '__main__': unittest.main()
