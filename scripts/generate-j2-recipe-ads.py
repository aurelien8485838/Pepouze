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
print("J2 debug-only signed advertising fixture generated")
