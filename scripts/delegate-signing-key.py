#!/usr/bin/env python3
"""AR-1 (c), 21f77: certify a time-limited online signing key with an OFFLINE root key.

Run only on the operator's trusted offline workstation. The root private key never leaves it;
the delegated private key goes to the isolated signing CI secret. Produces the canonical
certificate verified by SigningKeyDelegation.java. Validity <= 90 days; serial strictly
increasing (a higher serial revokes every earlier certificate once accepted by phones)."""
import argparse
import re
import subprocess
from pathlib import Path

HEADER = 'pepouze.key-delegation.v1'
MAX_VALIDITY_MS = 90 * 24 * 60 * 60 * 1000


def spki_der(public_pem):
    der = subprocess.run(['openssl', 'pkey', '-pubin', '-in', str(public_pem), '-outform', 'DER'],
                         stdout=subprocess.PIPE, check=True, timeout=60).stdout
    if not 200 <= len(der) <= 1024:
        raise ValueError('unsupported delegated key')
    return der


def canonical(family, serial, not_before, not_after, spki):
    if family not in ('security', 'advertising'):
        raise ValueError('invalid family')
    if not (0 < serial <= 2**63 - 1 and 0 < not_before < not_after <= 2**63 - 1 and not_after - not_before <= MAX_VALIDITY_MS):
        raise ValueError('invalid delegation fields')
    return f'{HEADER}\n{family}\n{serial}\n{not_before}\n{not_after}\n{spki.hex()}\n'.encode('ascii')


def certify(family, root_key, delegated_public, serial, not_before, not_after):
    if Path(root_key).resolve() == Path(delegated_public).resolve():
        raise ValueError('root and delegated key must differ')
    body = canonical(family, serial, not_before, not_after, spki_der(delegated_public))
    signature = subprocess.run(['openssl', 'dgst', '-sha256', '-sign', str(Path(root_key).resolve()),
                                '-sigopt', 'rsa_padding_mode:pkcs1'], input=body, stdout=subprocess.PIPE,
                               check=True, timeout=60).stdout
    if not 256 <= len(signature) <= 512:
        raise ValueError('unsupported signature length')
    return body + signature.hex().encode('ascii') + b'\n'


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--family', choices=('security', 'advertising'), required=True)
    p.add_argument('--root-key', required=True, type=Path, help='offline root private key (PEM)')
    p.add_argument('--delegated-public', required=True, type=Path, help='online signing public key (PEM)')
    p.add_argument('--serial', required=True, type=int)
    p.add_argument('--not-before-ms', required=True, type=int)
    p.add_argument('--days', required=True, type=int, help='validity in days, at most 90')
    p.add_argument('--output', required=True, type=Path)
    a = p.parse_args()
    try:
        if not 1 <= a.days <= 90:
            raise ValueError('validity must be 1..90 days')
        data = certify(a.family, a.root_key, a.delegated_public, a.serial, a.not_before_ms,
                       a.not_before_ms + a.days * 24 * 60 * 60 * 1000)
        if not re.fullmatch(rb'[ -~\n]+', data):
            raise ValueError('non canonical output')
        with a.output.open('xb') as f:
            f.write(data)
    except (ValueError, OSError, subprocess.SubprocessError):
        p.exit(1, 'Delegation failed; nothing produced.\n')


if __name__ == '__main__':
    main()
