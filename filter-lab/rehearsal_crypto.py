"""Local cryptographic rehearsal; generates disposable keys, exports no signed feed.

This is not the operator signing path and cannot accept an operator key.
"""
import importlib.util
import io
from pathlib import Path
import subprocess
import tempfile
import zipfile
import signing_plan as s
import registry as r

SCRIPTS = Path(__file__).resolve().parents[1] / 'scripts'

def load(name):
    spec = importlib.util.spec_from_file_location(name, SCRIPTS / (name + '.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

signer = load('sign-security-feed')
verifier = load('verify-filter-bundle')


def rehearse(inputs, psl, psl_hash, now):
    """Inputs per family: (bundle, reserved plan, current registry, external floor).

    Return only public verification metadata; keys and signed bodies are temporary.
    Caller must supply the independently obtained expected sequence floors.
    """
    if set(inputs) != {'security', 'advertising'}:
        raise ValueError('both families required')
    now_ms = int(r.stamp(now).timestamp()) * 1000
    pairs = {}
    with tempfile.TemporaryDirectory(prefix='pepouz-rehearsal-') as tmp:
        for family in ('security', 'advertising'):
            bundle, plan, db, floor = inputs[family]
            if (plan['schema'] != 'pepouz.filterlab.signing.rehearsal.v1' or
                plan['family'] != family or plan['signature'] != 'forbidden' or
                plan['publication'] != 'forbidden' or plan['admissible'] is not False):
                raise ValueError('not a rehearsal plan')
            seq = plan['sequence']
            if type(floor) is not int or type(seq) is not int or not 0 <= floor < seq <= s.MAX_SEQUENCE:
                raise ValueError('sequence floor')
            if db.in_transaction or not r.stamp(plan['prepared_at']) <= r.stamp(now):
                raise ValueError('registry or preparation time')
            expiry = plan['expires_at']
            m = s.inspect(bundle, plan['bundle_sha256'], family, now, expiry)
            if plan['qualified_at'] != m['as_of'] or s.recheck(db,bundle,family,now,expiry) != m['selection_sha256']:
                raise ValueError('current selection binding')
            with zipfile.ZipFile(io.BytesIO(bundle)) as z:
                body = z.read('candidate.txt')
            expiry_ms = int(r.stamp(expiry).timestamp()) * 1000
            canonical = f"pepouze.{family}-feed.v1\n{plan['source']}\n{seq}\n{expiry_ms}\n{len(body)}\n{r.digest(body)}\n".encode('ascii')
            if r.digest(canonical) != plan['canonical_sha256']:
                raise ValueError('canonical plan mismatch')
            # Never accept private keys from outside the rehearsal.
            root = Path(tmp)/family
            root.mkdir(mode=0o700)
            key, pub, feed, manifest = (root/n for n in ('private','public','body','manifest'))
            subprocess.run(['openssl','genpkey','-algorithm','RSA','-pkeyopt','rsa_keygen_bits:2048','-out',str(key)],check=True,capture_output=True,timeout=60)
            key.chmod(0o600)
            subprocess.run(['openssl','pkey','-in',str(key),'-pubout','-out',str(pub)],check=True,capture_output=True,timeout=15)
            feed.write_bytes(body)
            wire = signer.sign(feed,key,plan['source'],seq,expiry_ms,now_ms,m['body_sha256'],psl,psl_hash,family)
            if b'\n'.join(wire.split(b'\n')[:6])+b'\n' != canonical:
                raise ValueError('historical signer differs from plan')
            manifest.write_bytes(wire)
            key.unlink()
            pairs[family]=(manifest,feed,pub,plan['source'],floor,r.digest(pub.read_bytes()),m['body_sha256'])
        verified = verifier.verify_bundle(pairs['security'],pairs['advertising'],psl,psl_hash,now_ms)
    return {'schema':'pepouz.filterlab.crypto.rehearsal.v1','technical_checks':'passed','families':verified,
            'operational_approval':False,'publication':'forbidden','temporary_keys':True}
