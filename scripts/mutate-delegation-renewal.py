#!/usr/bin/env python3
"""21f80 mutation campaign: online key-delegation renewal and rotation (host only)."""
import pathlib, shutil, subprocess, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
J = 'app/src/main/java/fr/bloquepub/app/'
MUTATIONS = [
    ('feed accepted with old key', J+'SignedFeedBootstrap.java', 'SecurityFeedManifest.verify(family,p.source,next.key,floor,now,', 'SecurityFeedManifest.verify(family,p.source,current.key,floor,now,'),
    ('invalid certificate reported unchanged', J+'SignedFeedBootstrap.java', 'catch(IOException invalid){return DelegationRenewal.FAILED;}', 'catch(IOException invalid){return DelegationRenewal.UNCHANGED;}'),
    ('offline reported unchanged', J+'SignedFeedBootstrap.java', 'catch(IOException unavailable){return DelegationRenewal.FAILED;}', 'catch(IOException unavailable){return DelegationRenewal.UNCHANGED;}'),
    ('older serial rotates', J+'SignedFeedBootstrap.java', 'if(next.serial<=current.serial)return DelegationRenewal.UNCHANGED;', ''),
    ('delegation route may reuse body route', J+'SignedFeedBootstrap.java', '||(p.delegated()&&!routes.add(route(p.delegation)))', ''),
    ('rotation not persisted', J+'DelegatedTrust.java', '        accept(certificate, now);\n        return next;', '        return next;'),
    ('runtime not rebuilt after rotation', J+'Rules.java', 'if(r==SignedFeedBootstrap.DelegationRenewal.ROTATED)invalidateRuntime();', ''),
    ('renewal after maintenance', J+'Rules.java', '            renewDelegations(c);\n            RuleRuntime target=maintenanceRuntime(c);', '            RuleRuntime target=maintenanceRuntime(c);\n            renewDelegations(c);'),
    ('transport follows redirects', J+'SecurityFeedTransport.java', 'connection.setInstanceFollowRedirects(false);\n            connection.setUseCaches(false);\n            connection.setRequestMethod("GET");\n            connection.setRequestProperty("Accept-Encoding", "identity");\n            connection.setRequestProperty("Cache-Control", "no-cache, no-store");\n            if (connection.getResponseCode() != 200) throw new IOException("Delegation HTTP status rejected");', 'connection.setUseCaches(false);\n            connection.setRequestMethod("GET");\n            connection.setRequestProperty("Accept-Encoding", "identity");\n            connection.setRequestProperty("Cache-Control", "no-cache, no-store");\n            if (connection.getResponseCode() != 200) throw new IOException("Delegation HTTP status rejected");'),
    ('stale cache accepted', J+'SecurityFeedTransport.java', 'if (!Net.freshAge(connection.getHeaderField("Age"))) throw new IOException("Cached delegation rejected");', ''),
]
STEPS = [['bash','scripts/test-experimental-feed.sh'],['bash','scripts/test.sh'],['python3','scripts/test-experimental-privacy.py']]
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
