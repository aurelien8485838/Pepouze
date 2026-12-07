#!/usr/bin/env python3
"""21f74 mutation campaign for the durable crash-report consent (host only).

Each mutation removes or weakens one safety guard in a temporary copy of the sources, then runs
scripts/test-crash-durable.sh there. A mutation is "killed" when the suite fails. Survivors are
reported, never hidden: they designate guards that host tests cannot observe."""
import pathlib, shutil, subprocess, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
J = 'app/src/main/java/fr/bloquepub/app/'
MUTATIONS = [
    ('file: digest not checked', J+'CrashWindowFile.java', 'if (!MessageDigest.isEqual(expected, actual)) throw', 'if (false) throw'),
    ('file: future format accepted', J+'CrashWindowFile.java', 'b.getInt() != FORMAT', 'b.getInt() < 0'),
    ('file: residual tombstone fields accepted', J+'CrashWindowFile.java', 'if (version != 0 || consentAt != 0 || consumedThrough != 0 || scope != 0) throw', 'if (false) throw'),
    ('file: semantic validity not checked', J+'CrashWindowFile.java', 'if (kind != 1 || !w.valid())', 'if (kind != 1)'),
    ('file: revocation fallback removed', J+'CrashWindowFile.java', 'try { disk.delete(path);', 'try { if (true) throw new IOException("m"); disk.delete(path);'),
    ('file: residual file after fallback ignored', J+'CrashWindowFile.java', 'if (Files.exists(path)) throw new IOException("Revocation not confirmed");', ''),
    ('file: directory sync error ignored', J+'CrashWindowFile.java', '            disk.syncDirectory(path.getParent());\n        } catch (RuntimeException e) {', '            try { disk.syncDirectory(path.getParent()); } catch (IOException ignored) {}\n        } catch (RuntimeException e) {'),
    ('file: data not fsynced', J+'CrashWindowFile.java', '                disk.syncFile(out);', ''),
    ('file: system sync without fsync', J+'CrashWindowFile.java', '{ out.flush(); out.getFD().sync(); }', '{ out.flush(); }'),
    ('file: temps not cleaned', J+'CrashWindowFile.java', 'for (Path p : paths) try { Files.deleteIfExists(p); }', 'for (Path p : paths) try { }'),
    ('recovery: resume ignores scope', J+'CrashRecovery.java', 'if (!w.valid() || w.scope != scope || now < w.consumedThrough) { store.commit(null); return false; }', 'if (!w.valid() || now < w.consumedThrough) { store.commit(null); return false; }'),
    ('recovery: resume allowed without qualified scope', J+'CrashRecovery.java', 'if (fault || transport == null || scope == 0 || now <= 0) return false;', 'if (fault || transport == null || now <= 0) return false;'),
    ('recovery: resume allowed without transport', J+'CrashRecovery.java', 'if (fault || transport == null || scope == 0 || now <= 0) return false;', 'if (fault || scope == 0 || now <= 0) return false;'),
    ('recovery: resume ignores clock rollback', J+'CrashRecovery.java', 'if (!w.valid() || w.scope != scope || now < w.consumedThrough) { store.commit(null); return false; }', 'if (!w.valid() || w.scope != scope) { store.commit(null); return false; }'),
    ('recovery: update keeps old window', J+'CrashRecovery.java', 'if (w.version != version) store.commit(new Window(version, now, now, scope));', ''),
    ('recovery: mismatch keeps stored consent', J+'CrashRecovery.java', 'now < w.consumedThrough) { store.commit(null); return false; }', 'now < w.consumedThrough) { return false; }'),
    ('recovery: recover ignores scope', J+'CrashRecovery.java', 'w.version != version || w.scope != scope || now', 'w.version != version || now'),
    ('recovery: confirm adopts foreign scope', J+'CrashRecovery.java', 'old.version == version && old.scope == scope', 'old.version == version'),
    ('recovery: revoke never clears fault', J+'CrashRecovery.java', 'store.commit(null); fault = false; return true;', 'store.commit(null); return true;'),
    ('recovery: consumption not committed', J+'CrashRecovery.java', 'store.commit(new Window(version, w.consentAt, now, scope));', ''),
    ('recovery: resume fault reported as success', J+'CrashRecovery.java', '} catch (IOException | RuntimeException e) { fault = true; return false; }\n    }\n    /** Revocation', '} catch (IOException | RuntimeException e) { return false; }\n    }\n    /** Revocation'),
    ('recovery: scope ignores retention policy', J+'CrashRecovery.java', '+ "\\n" + recipient + "\\n" + retentionPolicy)', '+ "\\n" + recipient)'),
    ('android: API 26-29 accepted', J+'AndroidCrashHistory.java', 'SDK_INT >= 30', 'SDK_INT >= 26'),
    ('android: null entry skipped', J+'AndroidCrashHistory.java', 'if (exit == null) throw new IOException("Exit history unavailable");', 'if (exit == null) continue;'),
    ('android: oversize list accepted', J+'AndroidCrashHistory.java', 'exits.size() > CrashExitWindow.LIMIT', 'exits.size() > 1000'),
    ('android: platform exception not contained', J+'AndroidCrashHistory.java', '} catch (RuntimeException e) {', '} catch (IllegalStateException e) {'),
    ('android: other pid requested', J+'AndroidCrashHistory.java', 'app.getPackageName(), 0,', 'app.getPackageName(), 1,'),
]

def run(tree):
    p = subprocess.run(['bash', 'scripts/test-crash-durable.sh'], cwd=tree, capture_output=True, text=True, timeout=600)
    return p.returncode

def main():
    killed, survivors = 0, []
    with tempfile.TemporaryDirectory() as tmp:
        base = pathlib.Path(tmp) / 'tree'
        shutil.copytree(ROOT, base, ignore=shutil.ignore_patterns('.git'))
        if run(base) != 0:
            print('UNMUTATED SUITE FAILS'); return 2
        for name, rel, old, new in MUTATIONS:
            f = base / rel
            original = f.read_text(encoding='utf-8')
            if original.count(old) != 1:
                print(f'INVALID MUTATION (pattern count {original.count(old)}): {name}'); return 2
            f.write_text(original.replace(old, new), encoding='utf-8')
            try:
                code = run(base)
            finally:
                f.write_text(original, encoding='utf-8')
            if code != 0: killed += 1; print(f'killed   {name}')
            else: survivors.append(name); print(f'SURVIVED {name}')
    print(f'Mutations: {len(MUTATIONS)}, killed {killed}, survived {len(survivors)}')
    for s in survivors: print(f'  survivor: {s}')
    return 0

if __name__ == '__main__':
    sys.exit(main())
