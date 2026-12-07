#!/usr/bin/env python3
"""21f75 mutation campaign: protection errors (Q60) and silent channels (Q74). Host only."""
import pathlib, shutil, subprocess, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
J = 'app/src/main/java/fr/bloquepub/app/'
S = 'app/src/main/res/values/strings.xml'
MUTATIONS = [
    ('channel sound kept', J+'Notifications.java', 'ch.setSound(null,null);', ''),
    ('channel vibration kept', J+'Notifications.java', 'ch.enableVibration(false);', ''),
    ('channel lights kept', J+'Notifications.java', 'ch.enableLights(false);', ''),
    ('legacy channel not deleted', J+'Notifications.java', 'try{n.deleteNotificationChannel(LEGACY_UPDATES);}catch(RuntimeException ignored){}', ''),
    ('update posted on legacy channel', J+'Notifications.java', 'new Notification.Builder(c,UPDATES)', 'new Notification.Builder(c,LEGACY_UPDATES)'),
    ('delete failure not contained', J+'Notifications.java', 'try{n.deleteNotificationChannel(LEGACY_UPDATES);}catch(RuntimeException ignored){}', 'try{n.deleteNotificationChannel(LEGACY_UPDATES);}catch(IllegalStateException ignored){}'),
    ('exception name stored again', J+'DnsVpn.java', 'ProtectionError.Code reason=ProtectionError.Code.START_FAILED;', 'ProtectionError.Code reason=ProtectionError.Code.START_FAILED;String leak=e.getClass().getSimpleName();'),
    ('unknown code interpreted', J+'ProtectionError.java', 'return Code.UNKNOWN;\n        }\n        // Free-text', 'return Code.START_FAILED;\n        }\n        // Free-text'),
    ('legacy exception name mapped to start', J+'ProtectionError.java', 'default: return Code.UNKNOWN;', 'default: return Code.START_FAILED;'),
    ('legacy resume text lost', J+'ProtectionError.java', 'case "Reprise automatique indisponible": return Code.RESUME_UNAVAILABLE;', ''),
    ('two codes share a message', J+'ProtectionErrorText.java', 'case RESUME_UNAVAILABLE: return R.string.ui_error_resume;', 'case RESUME_UNAVAILABLE: return R.string.ui_error_auto_start;'),
    ('boot writes free text', J+'BootReceiver.java', 'ProtectionError.encode(boot?ProtectionError.Code.AUTO_START_UNAVAILABLE:ProtectionError.Code.RESUME_UNAVAILABLE)', 'boot?"Démarrage automatique indisponible":"Reprise automatique indisponible"'),
    ('jargon in message', S, 'La protection s’est interrompue.', 'Le tunnel VPN s’est interrompu.'),
    ('battery: Android 8 accepted', J+'BatteryHelp.java', 'sdk >= 28 &&', 'sdk >= 26 &&'),
    ('battery: shown without protection request', J+'BatteryHelp.java', ' && protectionRequested;', ';'),
    ('battery: not read on resume', J+'MainActivity.java', '        updateBatteryHelp();\n', ''),
    ('battery: restriction ignored', J+'MainActivity.java', 'restricted=am!=null&&am.isBackgroundRestricted();', 'restricted=false;'),
    ('alert: revoke not explained', J+'DnsVpn.java', 'getSharedPreferences("bp",0).edit().putString(ProtectionError.KEY,ProtectionError.encode(ProtectionError.Code.VPN_REVOKED)).apply();', ''),
    ('alert: revoke silent', J+'DnsVpn.java', 'Notifications.protectionStopped(this,ProtectionError.Code.VPN_REVOKED);', ''),
    ('alert: not cleared on start', J+'DnsVpn.java', 'Notifications.clearProtectionStopped(this);', ''),
    ('alert: exhausted recovery silent', J+'DnsVpn.java', 'recovering=false;Notifications.protectionStopped(this,reason);stopSelf();}', 'recovering=false;stopSelf();}'),
    ('alert: policy gate removed', J+'Notifications.java', 'if(!AlertPolicy.notify(code))return;', ''),
    ('alert: choice notifies', J+'AlertPolicy.java', 'case AUTO_START_UNAVAILABLE: case RESUME_UNAVAILABLE: return true;', 'case AUTO_START_UNAVAILABLE: case RESUME_UNAVAILABLE: case CHOICE_NOT_SAVED: return true;'),
    ('alert: boot silent', J+'BootReceiver.java', 'Notifications.protectionStopped(context,code);', ''),
    ('alert: incident generic', J+'MainActivity.java', 'description=ProtectionErrorText.incident(ProtectionError.decode(error));', 'description=R.string.brand_error_detail;'),
    ('alert: unknown incident specific', J+'ProtectionErrorText.java', 'code == null || code == ProtectionError.Code.UNKNOWN ?', 'code == null ?'),
    ('tip: shown although always-on', J+'AlwaysOnTip.java', ' && !Boolean.TRUE.equals(alwaysOn);', ';'),
    ('tip: shown while inactive', J+'AlwaysOnTip.java', 'return active && !dismissed', 'return !dismissed'),
    ('tip: dismissal not persisted', J+'MainActivity.java', 'getSharedPreferences("bp",0).edit().putBoolean(AlwaysOnTip.DISMISSED,true).apply();', ''),
    ('tip: always-on never observed', J+'DnsVpn.java', 'alwaysOn=observedAlwaysOn();', ''),
    ('tip: recommends lockdown', S, 'activez « VPN permanent » pour Pépouz’.', 'activez « VPN permanent » et « Bloquer les connexions sans VPN ».'),
    ('bypass: any setting counts', J+'PrivateDnsCheck.java', 'return sdk >= 28 && strictProviderName != null && !strictProviderName.trim().isEmpty();', 'return sdk >= 28;'),
    ('bypass: blank name counts', J+'PrivateDnsCheck.java', ' && !strictProviderName.trim().isEmpty();', ';'),
    ('bypass: not reset with tunnel', J+'DnsVpn.java', 'excludedAppsApplied=false;privateDnsBypass=false;', 'excludedAppsApplied=false;'),
    ('bypass: notification ignores it', J+'DnsVpn.java', 'resolve(active,recovering,tcp,false,dnsOutage,privateDnsBypass)', 'resolve(active,recovering,tcp,false,dnsOutage,false)'),
    ('bypass: home ignores it', J+'MainActivity.java', 'DnsVpn.dnsOutage,DnsVpn.privateDnsBypass);', 'DnsVpn.dnsOutage,false);'),
    ('bypass: state never selected', J+'HomeUiState.java', '        if (privateDnsBypass) return BYPASSED;\n', ''),
    ('bypass: counted as full', J+'HomeUiState.java', 'boolean full() { return this == ACTIVE; }', 'boolean full() { return this == ACTIVE || this == BYPASSED; }'),
    ('message without action', S, 'Votre choix n’a pas été enregistré. Réessayez.', 'Votre choix n’a pas été enregistré.'),
]
HOME = ('out=$(mktemp -d) && src=app/src/main/java/fr/bloquepub/app && javac --release 17 -d "$out" "$src/TcpHealth.java" '
        '"$src/HomeUiState.java" tests/HomeUiStateTest.java && java -cp "$out" fr.bloquepub.app.HomeUiStateTest')
STEPS = [['bash','-c',HOME],['bash','scripts/test-protection-ui.sh'],['python3','scripts/test-ui-policy.py'],['bash','scripts/test-experimental-feed.sh']]
def run(tree):
    for cmd in STEPS:
        if subprocess.run(cmd, cwd=tree, capture_output=True, text=True, timeout=900).returncode != 0: return 1
    return 0
def main():
    killed, survivors = 0, []
    with tempfile.TemporaryDirectory() as tmp:
        base = pathlib.Path(tmp)/'tree'; shutil.copytree(ROOT, base, ignore=shutil.ignore_patterns('.git','__pycache__'))
        if run(base) != 0: print('UNMUTATED SUITE FAILS'); return 2
        selected=[m for m in MUTATIONS if len(sys.argv)<2 or sys.argv[1] in m[0]]
        for name, rel, old, new in selected:
            f = base/rel; orig = f.read_text(encoding='utf-8')
            if orig.count(old) != 1: print(f'INVALID MUTATION ({orig.count(old)}): {name}'); return 2
            f.write_text(orig.replace(old,new,1), encoding='utf-8')
            try: code = run(base)
            finally: f.write_text(orig, encoding='utf-8')
            if code: killed += 1; print('killed  ', name)
            else: survivors.append(name); print('SURVIVED', name)
    print(f'Mutations: {len(selected)}, killed {killed}, survived {len(survivors)}')
    return 0
if __name__ == '__main__': sys.exit(main())
