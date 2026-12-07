import importlib.util
import pathlib
import subprocess
import tempfile
import unittest
import hashlib
import zipfile
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('sign', pathlib.Path(__file__).with_name('sign-security-feed.py'))
signer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signer)

def reference(p):
    path = p/'psl.zip'
    with zipfile.ZipFile(path, 'w') as z:
        z.writestr('test', b'\x00test\n\x00co.test\n\x01host.test\n\x01*.shared.test\n\x01!safe.shared.test\n')
    return path, hashlib.sha256(path.read_bytes()).hexdigest()

class SigningTest(unittest.TestCase):
    def test_interop(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d)
            psl, digest = reference(p)
            key = p/'key.pem'; pub = p/'pub.pem'; feed = p/'feed'
            feed.write_bytes(b'example.test\n')
            subprocess.run(['openssl','genpkey','-algorithm','RSA','-pkeyopt','rsa_keygen_bits:2048','-out',str(key)],check=True,stderr=subprocess.DEVNULL)
            subprocess.run(['openssl','pkey','-in',str(key),'-pubout','-out',str(pub)],check=True)
            approved = hashlib.sha256(feed.read_bytes()).hexdigest()
            wire = signer.sign(feed,key,'synthetic',2,200,100,approved,psl,digest)
            lines = wire.splitlines(keepends=True)
            canonical = b''.join(lines[:6]); sig = p/'sig'; sig.write_bytes(bytes.fromhex(lines[6].decode()))
            self.assertEqual(canonical, b'pepouze.security-feed.v1\nsynthetic\n2\n200\n13\n'+hashlib.sha256(feed.read_bytes()).hexdigest().encode()+b'\n')
            subprocess.run(['openssl','dgst','-sha256','-verify',str(pub),'-signature',str(sig)],input=canonical,check=True,stdout=subprocess.DEVNULL)
            # Verify the exact same fixture against the actual Android-independent Java code.
            root = pathlib.Path(__file__).resolve().parents[1]
            src = root/'app/src/main/java/fr/bloquepub/app'
            classes = p/'classes'; classes.mkdir()
            der = p/'pub.der'; manifest = p/'manifest'; manifest.write_bytes(wire)
            subprocess.run(['openssl','pkey','-pubin','-in',str(pub),'-outform','DER','-out',str(der)],check=True)
            names = ('RuleParser', 'FilterIndex', 'SecurityDomainFeed', 'SecurityFeedManifest', 'SecurityManifestWire')
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',str(classes),
                            *(str(src/(n+'.java')) for n in names),str(root/'tests/SecuritySigningInterop.java')],check=True,timeout=60)
            subprocess.run(['java','-cp',str(classes),'fr.bloquepub.app.SecuritySigningInterop',
                            str(der),str(manifest),str(feed)],check=True,timeout=60)
            advertising = signer.sign(feed,key,'synthetic',2,200,100,approved,psl,digest,'advertising')
            self.assertTrue(advertising.startswith(b'pepouze.advertising-feed.v1\n'))
            self.assertNotEqual(wire,advertising)
            manifest.write_bytes(advertising)
            subprocess.run(['java','-cp',str(classes),'fr.bloquepub.app.SecuritySigningInterop',
                            str(der),str(manifest),str(feed),'ADVERTISING'],check=True,timeout=60)
            with self.assertRaises(ValueError):
                signer.sign(feed,key,'synthetic',2,200,100,approved,psl,digest,'unknown')
            for source,seq,expiry in [('bad source',2,200),('synthetic',0,200),('synthetic',2,100),('synthetic',2,604800101),('synthetic',2**63,200)]:
                with self.assertRaises(ValueError): signer.sign(feed,key,source,seq,expiry,100,approved,psl,digest)
            feed.write_bytes(b'*\n')
            with self.assertRaises(ValueError): signer.sign(feed,key,'synthetic',2,200,100,approved,psl,digest)

    def test_review_gate_before_key_access(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d); feed = p/'feed'; key = p/'absent.pem'
            psl, digest = reference(p)
            feed.write_bytes(b'example.test\n')
            approved = hashlib.sha256(feed.read_bytes()).hexdigest()
            with patch.object(signer.subprocess, 'run') as openssl:
                for invalid in (None, '', '0'*64, approved.upper(), approved[:-1], 123):
                    with self.subTest(digest=invalid), self.assertRaises(ValueError):
                        signer.sign(feed,key,'synthetic',2,200,100,invalid,psl,digest)
                feed.write_bytes(b'other.test\n')
                with self.assertRaises(ValueError):
                    signer.sign(feed,key,'synthetic',2,200,100,approved,psl,digest)
                openssl.assert_not_called()
            # CLI requires the independent review digest before touching a key or output.
            output = p/'manifest'
            r = subprocess.run(['python3',str(pathlib.Path(signer.__file__)), '--feed',str(feed), '--psl',str(psl),'--psl-sha256',digest, '--key',str(key), '--source','synthetic','--sequence','2','--expires-ms','200','--output',str(output)],capture_output=True)
            self.assertEqual(r.returncode,2)
            self.assertFalse(output.exists())

    def test_family_size_gate_before_key_access(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d); feed=p/'feed'; psl,digest=reference(p)
            with patch.object(signer.subprocess,'run') as openssl:
                for family,cap in [('security',150000),('advertising',100000)]:
                    feed.write_bytes(b''.join(f'd{i}.test\n'.encode() for i in range(cap+1)))
                    with self.subTest(family=family), self.assertRaisesRegex(ValueError,'domain limit'):
                        signer.sign(feed,p/'absent','synthetic',2,200,100,hashlib.sha256(feed.read_bytes()).hexdigest(),psl,digest,family)
                openssl.assert_not_called()

    def test_suffix_gate(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d); feed = p/'feed'; key = p/'absent.pem'
            psl, digest = reference(p)
            with patch.object(signer.subprocess, 'run') as openssl:
                for domain in ('co.test', 'host.test', 'tenant.shared.test', 'google.com', 'GOOGLE.COM', 'storage.googleapis.com'):
                    feed.write_bytes((domain+'\n').encode())
                    with self.subTest(domain=domain), self.assertRaises(ValueError):
                        signer.sign(feed,key,'synthetic',2,200,100,hashlib.sha256(feed.read_bytes()).hexdigest(),psl,digest)
                feed.write_bytes(b'bad.example\n')
                approved = hashlib.sha256(feed.read_bytes()).hexdigest()
                for invalid in ('0'*64, None, ''):
                    with self.assertRaises(ValueError):
                        signer.sign(feed,key,'synthetic',2,200,100,approved,psl,invalid)
                openssl.assert_not_called()
            rules = signer.suffixes.load(psl,digest)
            for domain in ('safe.shared.test', 'sub.tenant.shared.test', 'bad.example', 'notgoogle.com'):
                self.assertFalse(signer.suffixes.blocked(domain,rules))
            psl.write_bytes(b'not a zip')
            with self.assertRaises(ValueError):
                signer.suffixes.load(psl,hashlib.sha256(psl.read_bytes()).hexdigest())

    def test_official_text_and_ancestors(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d)/'psl.txt'
            raw = b'// ===BEGIN ICANN DOMAINS===\ntest\nco.test\n// ===END ICANN DOMAINS===\n// ===BEGIN PRIVATE DOMAINS===\nmy.canva.site\n*.shared.example.test\n!safe.shared.example.test\n// ===END PRIVATE DOMAINS===\n'
            p.write_bytes(raw)
            rules = signer.suffixes.load(p, hashlib.sha256(raw).hexdigest())
            for domain in ('my.canva.site', 'canva.site', 'shared.example.test', 'example.test', 'tenant.shared.example.test'):
                self.assertTrue(signer.suffixes.blocked(domain, rules), domain)
            for domain in ('tenant.my.canva.site', 'safe.shared.example.test', 'sub.tenant.shared.example.test'):
                self.assertFalse(signer.suffixes.blocked(domain, rules), domain)
            for bad in (raw[:-35], raw.replace(b'// ===BEGIN PRIVATE DOMAINS===', b''), raw+b'bad.test\n'):
                p.write_bytes(bad)
                with self.assertRaises(ValueError):
                    signer.suffixes.load(p, hashlib.sha256(bad).hexdigest())

if __name__ == '__main__': unittest.main()
