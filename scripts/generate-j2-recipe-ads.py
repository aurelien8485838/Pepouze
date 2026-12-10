#!/usr/bin/env python3
"""CI-only signed Ads fixture, independently generated per build; no private key in APK."""
import hashlib
import pathlib
import subprocess
import tempfile
import time

out = pathlib.Path("app/src/debug/assets")
out.mkdir(parents=True, exist_ok=True)
# Two independently chosen controls; not a redistribution of the AdAway list.
body = b"pepouz:ads:scope:v1\ne:googleads.g.doubleclick.net\ne:pepouz-recipe-ads.invalid\n"
with tempfile.TemporaryDirectory() as tmp:
    key = pathlib.Path(tmp) / "key.pem"
    subprocess.run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", str(key)], check=True, capture_output=True)
    public = subprocess.check_output(["openssl", "pkey", "-in", str(key), "-pubout", "-outform", "DER"])
    expires = int(time.time() * 1000) + 2 * 86400000
    message = f"pepouze.advertising-feed.v1\nj2-recipe-ads\n1\n{expires}\n{len(body)}\n{hashlib.sha256(body).hexdigest()}\n".encode("ascii")
    signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", str(key)], input=message)
    (out / "signed-advertising-public.der").write_bytes(public)
    (out / "signed-advertising-domains.txt").write_bytes(body)
    (out / "signed-advertising-manifest.txt").write_bytes(message + signature.hex().encode("ascii") + b"\n")
    (out / "recipe-ads-pin.txt").write_text(hashlib.sha256(public).hexdigest(), encoding="ascii")
    # Keep both original rules and add a resolvable neutral domain solely for recipe proof.
    next_body = pathlib.Path("tests/fixtures/j3-ads-renewal.txt").read_bytes()
    if next_body != body + b"e:example.net\n":
        raise ValueError("Unexpected synthetic remote body")
    revision = subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip()
    if len(revision)!=40 or any(c not in "0123456789abcdef" for c in revision):
        raise ValueError("Invalid checkout revision")
    (out / "recipe-ads-revision.txt").write_text(revision,encoding="ascii")
    next_message = f"pepouze.advertising-feed.v1\nj2-recipe-ads\n2\n{expires}\n{len(next_body)}\n{hashlib.sha256(next_body).hexdigest()}\n".encode("ascii")
    next_signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", str(key)], input=next_message)
    (out / "recipe-ads-next-body.txt").write_bytes(next_body)
    # The next manifest is distributed to the CI server, never packaged in the APK.
    (out / "recipe-ads-next-manifest.txt").unlink(missing_ok=True)
    pathlib.Path("recipe-ads-next-manifest.txt").write_bytes(next_message + next_signature.hex().encode("ascii") + b"\n")
print("J2 debug-only signed advertising fixture generated")
