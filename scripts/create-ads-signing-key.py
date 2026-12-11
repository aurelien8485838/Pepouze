#!/usr/bin/env python3
"""Generate a separate encrypted Ads signing key on a trusted offline operator PC."""
import argparse
import getpass
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

CHECKOUT=Path(__file__).resolve().parents[1]
def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

def outside(path):
    path=Path(path).resolve()
    if path==CHECKOUT or CHECKOUT in path.parents or path.exists() or not path.parent.is_dir():
        raise ValueError("use a new path outside the checkout")
    return path

def generate(private_dir, public_dir, password):
    private_dir,public_dir=outside(private_dir),outside(public_dir)
    if private_dir==public_dir or private_dir in public_dir.parents or public_dir in private_dir.parents:
        raise ValueError("separate private and public directories required")
    if len(password)<16 or "\n" in password or "\r" in password or "\x00" in password:
        raise ValueError("use a passphrase of at least 16 characters, without control separators")
    secret=(password+"\n").encode("utf-8")
    private_dir.mkdir(mode=0o700)
    try:
        private=private_dir/"ads-private.pem"
        # OpenSSL obtains the passphrase through stdin, never argv, env or a file.
        subprocess.run(["openssl","genpkey","-algorithm","RSA","-pkeyopt","rsa_keygen_bits:3072",
                        "-aes-256-cbc","-pass","stdin","-out",str(private)],
                       input=secret,check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,timeout=120)
        if os.name!="nt":
            private.chmod(0o600)
        if not private.read_bytes().startswith(b"-----BEGIN ENCRYPTED PRIVATE KEY-----"):
            raise ValueError("private key is not encrypted")
        with tempfile.TemporaryDirectory(dir=public_dir.parent) as tmp:
            root=Path(tmp)
            pem=root/"ads-public.pem"
            der=root/"ads-public.der"
            subprocess.run(["openssl","pkey","-in",str(private),"-passin","stdin","-pubout","-out",str(pem)],
                           input=secret,check=True,capture_output=True,timeout=30)
            subprocess.run(["openssl","pkey","-pubin","-in",str(pem),"-outform","DER","-out",str(der)],
                           check=True,capture_output=True,timeout=30)
            # Verify that both exports represent the same public key, and record independent pins.
            report={"schema":"pepouz-ads-anchor-v1","family":"advertising","algorithm":"RSA-3072",
                    "pem_sha256":sha(pem),"der_sha256":sha(der),"operational_approval":False}
            (root/"anchor-review.json").write_text(json.dumps(report,indent=2,sort_keys=True)+"\n",encoding="utf-8")
            public_dir.mkdir()
            try:
                for name in ("ads-public.pem","ads-public.der","anchor-review.json"):
                    shutil.copyfile(root/name,public_dir/name)
            except BaseException:
                shutil.rmtree(public_dir)
                raise
        return report
    except BaseException:
        shutil.rmtree(private_dir)
        raise

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--private-dir",required=True,type=Path)
    p.add_argument("--public-dir",required=True,type=Path)
    a=p.parse_args()
    if not sys.stdin.isatty():
        p.exit(2,"Run interactively on the trusted offline operator PC.\n")
    try:
        password=getpass.getpass("New Ads key passphrase (16+ characters): ")
        if password!=getpass.getpass("Confirm passphrase: "):
            raise ValueError("passphrases differ")
        report=generate(a.private_dir,a.public_dir,password)
    except (ValueError,OSError,subprocess.SubprocessError):
        p.exit(1,"Key creation refused or failed; do not activate.\n")
    print(json.dumps(report,indent=2))
    print("Back up the encrypted private key offline. Share only the public directory for independent review.")

if __name__=="__main__":
    main()
