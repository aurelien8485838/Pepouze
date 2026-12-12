#!/usr/bin/env python3
"""Check an Ads operational candidate offline and online; never approve or publish."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import time

def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + ".py"))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("manifest", "body", "key", "psl", "output"):
        parser.add_argument("--" + name, required=True, type=Path)
    for name in ("source", "key-sha256", "body-sha256", "psl-sha256", "manifest-url", "body-url"):
        parser.add_argument("--" + name, required=True)
    parser.add_argument("--floor", required=True, type=int)
    parser.add_argument("--network-label", choices=("network-1", "network-2"), default=None,
                        help="Operator-assigned label; does not prove network independence")
    parser.add_argument("--allow-network", required=True, action="store_true")
    parser.add_argument("--allow-short-cache-candidate", action="store_true",
                        help="Technical candidate only: max-age <=300, Age still zero")
    args = parser.parse_args(argv)
    bundle = load("verify-filter-bundle")
    host = load("probe-security-host")
    if args.output.exists() or args.floor < 0:
        parser.error("existing output or invalid floor")
    if host.endpoint(args.manifest_url) == host.endpoint(args.body_url):
        parser.error("distinct HTTPS routes required")
    with tempfile.TemporaryDirectory() as work:
        root = Path(work)
        manifest, body, key, psl = (root / n for n in ("manifest", "body", "key", "psl"))
        for src, dst, limit in ((args.manifest, manifest, 2048), (args.body, body, 4194304),
                                (args.key, key, 16384), (args.psl, psl, 4194304)):
            dst.write_bytes(bundle.v.bounded(src, limit))
        def verify():
            return bundle.verify_ads_only(
                (manifest, body, key, args.source, args.floor, args.key_sha256, args.body_sha256),
                psl, args.psl_sha256, time.time_ns() // 1000000)["advertising"]
        result = verify()
        def fetch(url, limit):
            if args.allow_short_cache_candidate:
                return host.fetch(url, limit, allow_short_cache=True)
            return host.fetch(url, limit)
        if fetch(args.manifest_url, 2048) != manifest.read_bytes():
            raise ValueError("remote manifest differs from reviewed candidate")
        if fetch(args.body_url, 4194304) != body.read_bytes():
            raise ValueError("remote body differs from reviewed candidate")
        if verify() != result:
            raise ValueError("candidate changed during verification")
        report = {"schema": "pepouz-j3-operational-candidate-v1",
                  "technical_checks": "passed", "operational_approval": False,
                  "hosting_policy": "short-cache-candidate-age-zero" if args.allow_short_cache_candidate else "strict-no-store",
                  "source": args.source, "advertising": result,
                  "network_label": args.network_label,
                  "network_independence_verified": False,
                  "checked_at_utc_ms": time.time_ns() // 1000000,
                  "reviewed_body_sha256": args.body_sha256,
                  "reviewed_key_sha256": args.key_sha256,
                  "reviewed_psl_sha256": args.psl_sha256,
                  "manifest_sha256": hashlib.sha256(manifest.read_bytes()).hexdigest(),
                  "body_url": args.body_url, "manifest_url": args.manifest_url,
                  "previous_floor": args.floor,
                  "remaining": ["source rights", "DNS provider conditions",
                                "independent operator trust approval", "second network",
                                "operational Android APK", "physical device qualification"]}
        with args.output.open("x", encoding="utf-8") as out:
            json.dump(report, out, sort_keys=True, indent=2)
            out.write("\n")
    print("Technical candidate verified; no operational approval.")

if __name__ == "__main__":
    main()
