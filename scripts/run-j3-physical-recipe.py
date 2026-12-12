#!/usr/bin/env python3
"""One operator-driven physical recipe; no release approval or automated VPN consent."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT=Path(__file__).resolve().parent
PKG="fr.bloquepub.app.experimental"

def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

def run(script,*args):
    subprocess.run([sys.executable,str(ROOT/script),*map(str,args)],check=True)

def recipe(a,confirm=input):
    output=a.output.resolve()
    if output.exists() or not output.parent.is_dir() or output==ROOT.parent or ROOT.parent in output.parents:
        raise ValueError("use a new report directory outside checkout")
    for tool in ("adb","aapt","openssl"):
        if not shutil.which(tool):
            raise ValueError("missing prerequisite: "+tool)
    for path,pin in ((a.apk,a.apk_sha256),(a.probe_apk,a.probe_sha256),(a.psl,a.psl_sha256)):
        if not re.fullmatch(r"[0-9a-f]{64}",pin) or sha(path)!=pin:
            raise ValueError("input digest mismatch")
    if not 1<=a.samples<=60 or not 1<=a.interval<=60:
        raise ValueError("invalid sampling parameters")
    output.mkdir()
    setup=output/"installation.json"
    probes=output/"probes.json"
    resources=output/"resources.json"
    index={"schema":"pepouz-physical-recipe-v1","operational_approval":False,
           "publication_authorized":False,"status":"INCOMPLETE","apk_sha256":a.apk_sha256,
           "probe_sha256":a.probe_sha256}
    try:
        run("install-j3-device-recipe.py","--apk",a.apk,"--apk-sha256",a.apk_sha256,
            "--psl",a.psl,"--psl-sha256",a.psl_sha256,"--output",setup,"--consent-install-and-network")
        print("On the test phone, accept Android VPN consent manually. Do not use a critical device.")
        print("Start the experimental VPN with: adb shell am start -n "+PKG+"/fr.bloquepub.app.VpnRecipeActivity")
        if confirm("Type READY only after checking the VPN is active: ").strip()!="READY":
            return index
        run("run-j3-physical-probes.py","--setup",setup,"--apk-sha256",a.apk_sha256,
            "--probe-apk",a.probe_apk,"--probe-sha256",a.probe_sha256,
            "--output",probes,"--consent-probes")
        run("collect-j3-device.py","--apk-sha256",a.apk_sha256,"--samples",a.samples,
            "--interval",a.interval,"--output",resources,"--consent","--extended")
        sr=json.loads(setup.read_text(encoding="utf-8"))
        pr=json.loads(probes.read_text(encoding="utf-8"))
        rr=json.loads(resources.read_text(encoding="utf-8"))
        if pr.get("status")!="FIXED_PROBES_PASS" or pr.get("passed")!=24 or pr.get("expected")!=24 or not pr.get("latency_us"):
            raise ValueError("incomplete probe evidence")
        if rr.get("status")!="OBSERVATIONS_ONLY" or rr.get("apk_sha256")!=a.apk_sha256:
            raise ValueError("incomplete resource evidence")
        if (sr.get("status")!="INSTALLED_NOT_QUALIFIED" or sr.get("apk_sha256")!=a.apk_sha256
                or pr.get("apk_sha256")!=a.apk_sha256 or pr.get("probe_sha256")!=a.probe_sha256
                or not re.fullmatch(r"[0-9a-f]{64}",str(sr.get("candidate_sha256","")))
                or pr.get("candidate_sha256")!=sr.get("candidate_sha256")):
            raise ValueError("inconsistent setup and probe identity")
        index["candidate_sha256"]=sr["candidate_sha256"]
        index["status"]="FIXED_PROBES_AND_OBSERVATIONS_COMPLETE"
        return index
    finally:
        index["reports_sha256"]={f.name:sha(f) for f in (setup,probes,resources) if f.is_file()}
        with (output/"recipe-index.json").open("x",encoding="utf-8") as out:
            json.dump(index,out,sort_keys=True,indent=2)
        print("Stop the experimental VPN when finished: adb shell am start -a stop -n "+PKG+"/fr.bloquepub.app.VpnRecipeActivity")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("apk","probe-apk","psl","output"):p.add_argument("--"+n,type=Path,required=True)
    for n in ("apk-sha256","probe-sha256","psl-sha256"):p.add_argument("--"+n,required=True)
    p.add_argument("--samples",type=int,default=5)
    p.add_argument("--interval",type=int,default=10)
    p.add_argument("--consent-physical-recipe",action="store_true",required=True)
    a=p.parse_args()
    try:
        r=recipe(a)
        if r["status"]=="INCOMPLETE":p.exit(1,"Recipe incomplete; no release approval.\n")
    except (ValueError,OSError,EOFError,KeyboardInterrupt,subprocess.SubprocessError):
        p.exit(1,"Recipe refused or incomplete; retain partial reports. No release approval.\n")
    print(r["status"]+"; not an operational approval.")

if __name__=="__main__":main()
