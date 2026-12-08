"""Research-only finite population zero-error bound; no admission."""
from math import comb

def upper_errors_zero(population, sample):
    if type(population) is not int or type(sample) is not int or not 1 <= sample <= population <= 200_000:
        raise ValueError("invalid population or sample")
    denominator = comb(population, sample)
    lo, hi = 0, population - sample
    while lo < hi:
        mid = (lo + hi + 1) // 2
        if 20 * comb(population - mid, sample) >= denominator:
            lo = mid
        else:
            hi = mid - 1
    return lo

def bound(population, sample, errors):
    if type(errors) is not int or errors != 0:
        raise ValueError("only zero-error case supported")
    k = upper_errors_zero(population, sample)
    return dict(population=population, sample=sample, upper_errors=k,
                upper_rate_numerator=k, upper_rate_denominator=population,
                scope="fixed finite frame only", qualified=False, admissible=False)
