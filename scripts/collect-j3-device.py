#!/usr/bin/env python3
"""Read-only, consented physical-device observations; never a release verdict."""
import argparse
import datetime
import hashlib
import json
import pathlib
import re
import subprocess
import time

PACKAGES = ("fr.bloquepub.app", "fr.bloquepub.app.experimental")


def adb(*args):
    result = subprocess.run(["adb", *args], capture_output=True, text=True,
                            timeout=20, check=False)
    if result.returncode:
        raise RuntimeError("ADB command failed; check USB debugging and authorization")
    return result.stdout.strip()


def require_physical():
    if adb("get-state") != "device":
        raise RuntimeError("Exactly one authorized Android device is required")
    if adb("shell", "getprop", "ro.kernel.qemu") == "1" or adb("shell", "getprop", "ro.boot.qemu") == "1":
        raise RuntimeError("Emulator is not a physical-device qualification")


def pss(text):
    match = re.search(r"TOTAL PSS:\s*(\d+)", text)
    if not match:
        match = re.search(r"(?m)^\s*TOTAL\s+(\d+)\s", text)
    if not match:
        raise RuntimeError("PSS unavailable; no measurement recorded")
    return int(match.group(1))


def installed_apk_hash(package):
    paths = adb("shell", "pm", "path", package).splitlines()
    if len(paths) != 1 or not re.fullmatch(r"package:/[A-Za-z0-9_./=+-]+/base\.apk", paths[0]):
        raise RuntimeError("Expected one universal base APK")
    result = adb("shell", "sha256sum", paths[0][len("package:"):])
    match = re.fullmatch(r"([0-9a-f]{64})\s+\S+", result)
    if not match:
        raise RuntimeError("Installed APK hash unavailable")
    return match.group(1)


def collect(package, samples, interval, expected_sha256):
    require_physical()
    sdk = int(adb("shell", "getprop", "ro.build.version.sdk"))
    abi = adb("shell", "getprop", "ro.product.cpu.abi")
    if not re.fullmatch(r"[a-zA-Z0-9_-]{1,40}", abi):
        raise RuntimeError("Unexpected ABI")
    package_info = adb("shell", "dumpsys", "package", package)
    version = re.search(r"(?m)^\s*versionCode=(\d+)\b", package_info)
    if not version:
        raise RuntimeError("Package unavailable")
    if installed_apk_hash(package) != expected_sha256:
        raise RuntimeError("Installed APK does not match expected SHA256")
    observations = []
    for index in range(samples):
        if not adb("shell", "pidof", package):
            raise RuntimeError("Application process not running")
        observations.append(pss(adb("shell", "dumpsys", "meminfo", package)))
        if index + 1 < samples:
            time.sleep(interval)
    if installed_apk_hash(package) != expected_sha256:
        raise RuntimeError("Installed APK changed during observations")
    return {
        "schema": "pepouz-j3-device-v2",
        "apk_sha256": expected_sha256,
        "utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "sdk": sdk, "abi": abi, "package": package,
        "version_code": int(version.group(1)),
        "pss_kib": observations,
        "pss_max_kib": max(observations),
        "sample_interval_seconds": interval,
        "status": "OBSERVATIONS_ONLY",
        "unverified": ["VPN packet routing", "filter effectiveness", "battery impact",
                       "latency", "accessibility"],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", choices=PACKAGES, default=PACKAGES[1])
    parser.add_argument("--samples", type=int, default=5)
    parser.add_argument("--interval", type=int, default=10)
    parser.add_argument("--output", type=pathlib.Path, required=True)
    parser.add_argument("--apk-sha256", required=True)
    parser.add_argument("--consent", action="store_true", required=True)
    args = parser.parse_args()
    if not 1 <= args.samples <= 60 or not 1 <= args.interval <= 60:
        parser.error("samples and interval must be between 1 and 60")
    if not re.fullmatch(r"[0-9a-f]{64}", args.apk_sha256):
        parser.error("Expected lowercase SHA256 of the exact candidate APK")
    report = collect(args.package, args.samples, args.interval, args.apk_sha256)
    data = (json.dumps(report, indent=2, sort_keys=True) + "\n").encode()
    with args.output.open("xb") as target:
        target.write(data)
    print("OBSERVATIONS_ONLY SHA256=" + hashlib.sha256(data).hexdigest())


if __name__ == "__main__":
    main()
