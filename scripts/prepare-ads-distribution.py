#!/usr/bin/env python3
"""Prepare a verified Ads distribution offline; never publish or generate trust."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import time

def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name+'.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

def main():
    p = argparse.ArgumentParser(description=__doc__)
    for name in ('feed','private-key','public-key','psl','output'):
        p.add_argument('--'+name, required=True, type=Path)
    for name in ('source','body-sha256','public-key-sha256','psl-sha256'):
        p.add_argument('--'+name, required=True)
    for name in ('sequence','floor','expires-ms'):
        p.add_argument('--'+name, required=True, type=int)
    a = p.parse_args()
    signer = load('sign-security-feed')
    verifier = load('verify-filter-bundle')
    try:
        if a.output.exists() or a.sequence <= a.floor:
            raise ValueError('existing output or rollback')
        now = time.time_ns()//1000000
        with tempfile.TemporaryDirectory(dir=a.output.parent) as tmp:
            stage = Path(tmp)/'distribution'
            stage.mkdir()
            body = stage/'signed-advertising-domains.txt'
            manifest = stage/'signed-advertising-manifest.txt'
            public = stage/'signed-advertising-public.der'
            pem = Path(tmp)/'public.pem'
            body.write_bytes(verifier.v.bounded(a.feed,4194304))
            pem.write_bytes(verifier.v.bounded(a.public_key,16384))
            manifest.write_bytes(signer.sign(body,a.private_key,a.source,a.sequence,a.expires_ms,now,a.body_sha256,a.psl,a.psl_sha256,'advertising'))
            result = verifier.verify_ads_only((manifest,body,pem,a.source,a.floor,a.public_key_sha256,a.body_sha256),a.psl,a.psl_sha256,time.time_ns()//1000000)
            public.write_bytes(subprocess.check_output(['openssl','pkey','-pubin','-in',str(pem),'-outform','DER'],timeout=15))
            if hashlib.sha256(public.read_bytes()).hexdigest() != result['advertising']['der_sha256']:
                raise ValueError('DER pin mismatch')
            (stage/'verification.json').write_text(json.dumps({'operational_approval':False,'source':a.source,'families':result},sort_keys=True,indent=2)+'\n',encoding='utf-8')
            # Reserve destination exclusively; never replace an existing distribution.
            a.output.mkdir()
            try:
                for item in stage.iterdir():
                    shutil.copyfile(item,a.output/item.name)
            except OSError:
                shutil.rmtree(a.output)
                raise
        print('Verified offline Ads package prepared; no publication or operational approval.')
    except (ValueError,OSError,subprocess.SubprocessError):
        p.exit(1,'Preparation rejected. Do not publish.\n')

if __name__ == '__main__':
    main()
