#!/usr/bin/env python3
"""21f78 mutation campaign: H4 protective upstream and AR-5 explicit fallback (host only)."""
import pathlib, shutil, subprocess, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
J = 'app/src/main/java/fr/bloquepub/app/'
MUTATIONS = [
    ('refusal triggers fallback', J+'Net.java', '                ProtectiveStatus.set(false);\n                return r;', '                if((r[3]&15)==5)throw new IOException("x");ProtectiveStatus.set(false);\n                return r;'),
    ('fallback silent', J+'Net.java', '        ProtectiveStatus.set(true);\n', ''),
    ('reduced never cleared', J+'Net.java', '                ProtectiveStatus.set(false);\n                return r;', '                return r;'),
    ('fallback with fresh budget', J+'Net.java', 'return resolveProfile(q,DnsProfile.STANDARD,budget,exchange);', 'return resolveProfile(q,DnsProfile.STANDARD,new Budget(12000),exchange);'),
    ('cancellation falls back', J+'Net.java', '                if(unavailable instanceof InterruptedIOException&&!(unavailable instanceof SocketTimeoutException))throw unavailable;\n            }\n        }\n        ProtectiveStatus.set(true);', '            }\n        }\n        ProtectiveStatus.set(true);'),
    ('DNS4EU in production', J+'Net.java', 'byte[] r=exchange.exchange(PROTECTIVE_ROUTE,q,budget);', 'byte[] r=exchange.exchange(i==0?PROTECTIVE_ROUTE:"https://protective.joindns4.eu/dns-query",q,budget);'),
    ('invalid protective answer trusted', J+'Net.java', '                if(!Dns.validResponse(q,r,question))throw new IOException("Réponse DNS invalide");\n                ProtectiveStatus.set(false);', '                ProtectiveStatus.set(false);'),
    ('selector ignored', J+'DnsPolicy.java', 'protective!=null&&useProtective.test(q.name)?protective:standard', 'protective!=null?protective:standard'),
    ('exceptions ignored upstream', J+'DnsVpn.java', 'return Rules.securityRequested(this)&&!exemptions.exempt(name);', 'return Rules.securityRequested(this);'),
    ('suffix not matched', J+'SecurityExemptions.java', '            i=n.indexOf(\'.\',i+1);\n            if(i<0)return false;', '            return false;'),
    ('partial label matched', J+'SecurityExemptions.java', 'String candidate=n.substring(i+1);', 'String candidate=n.substring(Math.max(0,i));'),
    ('home hides reduced state', J+'MainActivity.java', 'active&&Net.ProtectiveStatus.reduced()?R.string.ui_cyber_network_reduced:', ''),
    ('state survives tunnel', J+'DnsVpn.java', 'protectiveResolver=null;Net.ProtectiveStatus.set(false);', 'protectiveResolver=null;'),
]
STEPS = [['bash','scripts/test-protective-routing.sh'],['python3','scripts/test-experimental-privacy.py']]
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
