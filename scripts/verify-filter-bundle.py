#!/usr/bin/env python3
"""Offline joint admission checks. No publication or approval of source rights."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import time


def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name+'.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


v = load('verify-security-distribution')
q = load('qualify-security-feed')
s = load('security-feed-suffixes')


def verify_bundle(security, advertising, psl, psl_hash, now):
    # Each tuple: manifest, body, public PEM, source, floor, PEM digest, reviewed body digest.
    rules = s.load(psl, psl_hash)
    result, moduli = {}, []
    with tempfile.TemporaryDirectory() as directory:
        for family, args in [('security', security), ('advertising', advertising)]:
            manifest, body, key, source, floor, key_hash, body_hash = args
            dest = Path(directory)/family
            dest.mkdir()
            m, b, k = (dest/n for n in ('manifest', 'body', 'key'))
            for path, target, limit in [(manifest,m,2048),(body,b,4194304),(key,k,16384)]:
                target.write_bytes(v.bounded(path,limit))
            seq, expiry, length = v.verify(m,b,k,source,floor,now,key_hash,family)
            review = q.inspect(b, lambda domain: s.blocked(domain,rules), family=family)
            if review['sha256'] != body_hash:
                raise ValueError('body differs from independent review')
            modulus = subprocess.run(['openssl','rsa','-pubin','-in',str(k),'-modulus','-noout'],check=True,capture_output=True,timeout=15).stdout
            moduli.append(int(modulus.strip().split(b'=',1)[1],16))
            der = subprocess.run(['openssl','pkey','-pubin','-in',str(k),'-outform','DER'],check=True,capture_output=True,timeout=15).stdout
            result[family] = dict(sequence=seq,expires_ms=expiry,bytes=length,domains=review['unique_domains'],body_sha256=body_hash,der_sha256=hashlib.sha256(der).hexdigest())
    if moduli[0] == moduli[1]:
        raise ValueError('families share an RSA modulus')
    return result


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--psl',required=True,type=Path)
    p.add_argument('--psl-sha256',required=True)
    fields=('manifest','body','key','source','floor','key-sha256','body-sha256')
    for family in ('security','advertising'):
        for field in fields:
            p.add_argument('--'+family+'-'+field,required=True,type=int if field=='floor' else str)
    a=p.parse_args()
    def args(family):
        return tuple(getattr(a,family+'_'+field.replace('-','_')) for field in fields)
    try:
        result=verify_bundle(args('security'),args('advertising'),a.psl,a.psl_sha256,time.time_ns()//1000000)
        print(json.dumps({'technical_checks': 'passed', 'operational_approval': False, 'families':result},sort_keys=True))
    except (ValueError,OSError,subprocess.SubprocessError):
        p.exit(1,'Bundle rejected. Do not publish.\n')

if __name__=='__main__': main()
