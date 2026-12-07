#!/usr/bin/env python3
"""21f81 mutation campaign: crash-report consent screen and owner (host only)."""
import pathlib, shutil, subprocess, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
J = 'app/src/main/java/fr/bloquepub/app/'
MUTATIONS = [
    ('recipient configured', J+'CrashReportService.java', 'static final String RECIPIENT = null;', 'static final String RECIPIENT = "https://r.example/v1/crash";'),
    ('offered without recipient', J+'MainActivity.java', 'if(CrashReportAndroid.available())crashReportControls(advanced);', 'crashReportControls(advanced);'),
    ('offered on Android 10', J+'CrashReportService.java', 'static boolean supported(int sdk) { return sdk >= 30; }', 'static boolean supported(int sdk) { return sdk >= 26; }'),
    ('maintenance creates consent', J+'CrashReportService.java', 'if (!recovery.resume(now)) return CrashRecovery.Result.DISABLED;', 'if (!recovery.resume(now)) recovery.confirm(now, false);'),
    ('fault shown as off', J+'CrashReportService.java', 's == CrashRecovery.Status.OFF ? Consent.OFF : Consent.FAULT', 's == CrashRecovery.Status.ON ? Consent.ON : Consent.OFF'),
    ('scope ignores recipient', J+'CrashReportService.java', 'CrashRecovery.scopeOf(SCHEMA, recipient, RETENTION_POLICY)', 'CrashRecovery.scopeOf(SCHEMA, "fixed", RETENTION_POLICY)'),
    ('temps never cleaned', J+'CrashReportService.java', '        file.cleanTemps();\n', ''),
    ('job never maintains', J+'RefreshJob.java', '                    CrashReportAndroid.maintain(this);\n', ''),
]
STEPS = [['bash','scripts/test-crash-durable.sh'],['python3','scripts/test-experimental-privacy.py']]
def run(tree):
    return 1 if any(subprocess.run(c,cwd=tree,capture_output=True,text=True,timeout=900).returncode for c in STEPS) else 0
def main():
    killed, surv = 0, []
    with tempfile.TemporaryDirectory() as tmp:
        base = pathlib.Path(tmp)/'t'; shutil.copytree(ROOT, base, ignore=shutil.ignore_patterns('.git','__pycache__','node_modules'))
        if run(base): print('UNMUTATED SUITE FAILS'); return 2
        for name, rel, old, new in MUTATIONS:
            f = base/rel; o = f.read_text(encoding='utf-8')
            if o.count(old) != 1: print(f'INVALID MUTATION ({o.count(old)}): {name}'); return 2
            f.write_text(o.replace(old,new,1), encoding='utf-8')
            try: code = run(base)
            finally: f.write_text(o, encoding='utf-8')
            if code: killed += 1; print('killed  ', name)
            else: surv.append(name); print('SURVIVED', name)
    print(f'Mutations: {len(MUTATIONS)}, killed {killed}, survived {len(surv)}'); return 0
if __name__ == '__main__': sys.exit(main())
