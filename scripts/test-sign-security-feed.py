import importlib.util
import pathlib
import subprocess
import tempfile
import unittest
import hashlib
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('sign', pathlib.Path(__file__).with_name('sign-security-feed.py'))
signer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signer)

class SigningTest(unittest.TestCase):
    def test_interop(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d)
            key = p/'key.pem'; pub = p/'pub.pem'; feed = p/'feed'
            feed.write_bytes(b'example.test\n')
            subprocess.run(['openssl','genpkey','-algorithm','RSA','-pkeyopt','rsa_keygen_bits:2048','-out',str(key)],check=True,stderr=subprocess.DEVNULL)
            subprocess.run(['openssl','pkey','-in',str(key),'-pubout','-out',str(pub)],check=True)
            approved = hashlib.sha256(feed.read_bytes()).hexdigest()
            wire = signer.sign(feed,key,'synthetic',2,200,100,approved)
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
            for source,seq,expiry in [('bad source',2,200),('synthetic',0,200),('synthetic',2,100),('synthetic',2,604800101),('synthetic',2**63,200)]:
                with self.assertRaises(ValueError): signer.sign(feed,key,source,seq,expiry,100,approved)
            feed.write_bytes(b'*\n')
            with self.assertRaises(ValueError): signer.sign(feed,key,'synthetic',2,200,100,approved)

    def test_review_gate_before_key_access(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d); feed = p/'feed'; key = p/'absent.pem'
            feed.write_bytes(b'example.test\n')
            approved = hashlib.sha256(feed.read_bytes()).hexdigest()
            with patch.object(signer.subprocess, 'run') as openssl:
                for invalid in (None, '', '0'*64, approved.upper(), approved[:-1], 123):
                    with self.subTest(digest=invalid), self.assertRaises(ValueError):
                        signer.sign(feed,key,'synthetic',2,200,100,invalid)
                feed.write_bytes(b'other.test\n')
                with self.assertRaises(ValueError):
                    signer.sign(feed,key,'synthetic',2,200,100,approved)
                openssl.assert_not_called()
            # CLI requires the independent review digest before touching a key or output.
            output = p/'manifest'
            r = subprocess.run(['python3',str(pathlib.Path(signer.__file__)), '--feed',str(feed), '--key',str(key), '--source','synthetic','--sequence','2','--expires-ms','200','--output',str(output)],capture_output=True)
            self.assertEqual(r.returncode,2)
            self.assertFalse(output.exists())

if __name__ == '__main__': unittest.main()
