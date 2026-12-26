#!/usr/bin/env bash
# Visual review only: disposable emulator, demonstration APK, no qualification verdict.
set -euo pipefail
apk="$1"; out="$2"; mkdir -p "$out"
pkg="${PEPOUZ_CAPTURE_PACKAGE:-fr.pepouz.app.experimental}"
for attempt in 1 2 3; do
  sdkmanager 'emulator' 'platform-tools' 'system-images;android-35;google_apis;x86_64' > /dev/null && break
  test "$attempt" -lt 3; sleep 10
done
sudo chmod 666 /dev/kvm
export ANDROID_USER_HOME="$RUNNER_TEMP/pepouz-ui-user" ANDROID_AVD_HOME="$RUNNER_TEMP/pepouz-ui-user/avd"
mkdir -p "$ANDROID_AVD_HOME"
printf 'no\n' | avdmanager create avd --force --name pepouz-ui --package 'system-images;android-35;google_apis;x86_64' --path "$ANDROID_AVD_HOME/pepouz-ui.avd"
cfg="$ANDROID_AVD_HOME/pepouz-ui.avd/config.ini"
sed -i '/^hw.lcd\./d;/^skin\./d' "$cfg"
printf '%s\n' hw.lcd.width=1080 hw.lcd.height=2340 hw.lcd.density=420 skin.name=1080x2340 skin.path=1080x2340 hw.ramSize=3072 >> "$cfg"
export PATH="$ANDROID_HOME/platform-tools:$PATH" ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd pepouz-ui -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect > "$RUNNER_TEMP/ui-emulator.log" 2>&1 &
emu=$!
trap 'adb emu kill || true; kill "$emu" 2>/dev/null || true' EXIT
for attempt in $(seq 1 150); do
  [ "$(timeout 5s adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" = 1 ] && break
  kill -0 "$emu"; sleep 2
done
sleep 20
adb shell wm size 1080x2340; adb shell wm density 420; sleep 3; adb shell wm size; adb shell wm density
adb shell settings put global window_animation_scale 0
# A slow emulated system interface must not cover the application with its own error window.
adb shell settings put global hide_error_dialogs 1
adb install "$apk"
adb shell appops set "$pkg" ACTIVATE_VPN allow
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
shot() { sleep 2; adb exec-out screencap -p > "$out/$1.png"; test -s "$out/$1.png"; access "$1"; }
# Accessibility facts read from the real screen: a name and a 48 dp target for every control, nothing outside the screen.
access() {
  timeout 20s adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
  adb exec-out cat /sdcard/ui.xml > "$RUNNER_TEMP/access.xml" || true
  python3 - "$RUNNER_TEMP/access.xml" "$1" "$pkg" "$(adb shell wm density | tail -1 | tr -dc 0-9)" <<'PY' || true
import re,sys,xml.etree.ElementTree as E
root=E.parse(sys.argv[1]).getroot();d=int(sys.argv[4])/160;controls=0
def words(n): return ' '.join(filter(None,[n.get('text'),n.get('content-desc')]+[words(c) for c in n]))
for n in root.iter('node'):
    if n.get('package')!=sys.argv[3] or n.get('clickable')!='true': continue
    x0,y0,x1,y1=map(int,re.findall(r'-?\d+',n.get('bounds')));w,h=(x1-x0)/d,(y1-y0)/d;controls+=1
    if not words(n).strip(): print('ACCESS_NO_NAME',sys.argv[2],n.get('class'),n.get('bounds'))
    if w<47.5 or h<47.5: print('ACCESS_SMALL',sys.argv[2],words(n)[:40],round(w),round(h),n.get('bounds'))
print('ACCESS_CHECKED',sys.argv[2],controls)
PY
}
# Scroll the page and record its first visible labels, so a stuck page cannot pass unnoticed.
labels() { timeout 20s adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
  adb exec-out cat /sdcard/ui.xml | grep -o 'text="[^"]\+"' | md5sum; }
scroll() {
  before="$(labels)"
  for i in 1 2 3 4; do adb shell input swipe 540 "$1" 540 "$2" 600; sleep 1; done
  after="$(labels)"
  if [ "$before" != "$after" ]; then echo "SCROLL_OK $1 $2"; return 0; fi
  echo "SCROLL_STUCK_BY_SWIPE $1 $2"
  adb shell dumpsys activity top | grep -E 'ScrollView|LinearLayout' | head -12 || true
  key=PAGE_DOWN; if [ "$1" -lt "$2" ]; then key=PAGE_UP; fi
  adb shell input keyevent "$key" "$key" "$key" "$key"; sleep 1
  if [ "$before" != "$(labels)" ]; then echo "SCROLL_OK_BY_KEY"; else echo "SCROLL_STUCK_BY_KEY"; fi
}
# Tap a visible control by its text or accessibility label, scrolling if needed.
tap() {
  for attempt in $(seq 1 11); do
    timeout 20s adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    adb exec-out cat /sdcard/ui.xml > "$RUNNER_TEMP/ui.xml" || true
    xy="$(python3 - "$RUNNER_TEMP/ui.xml" "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
try: nodes=list(E.parse(sys.argv[1]).iter('node'))
except E.ParseError: nodes=[]
norm=lambda v:v.replace('\u2019',"'").replace('\u00a0',' ').casefold().strip()
for n in [n for n in reversed(nodes) if n.get('clickable')=='true']+nodes:
    # A row may carry its state under its name: the name alone is enough to find it.
    if any(v==norm(sys.argv[2]) or v.startswith((norm(sys.argv[2])+'\n',norm(sys.argv[2])+'. ')) for v in (norm(n.get('text')),norm(n.get('content-desc')))):
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)"
    # shellcheck disable=SC2086
    if [ -n "$xy" ]; then last_xy="$xy"; if [ -z "${only_locate:-}" ]; then adb shell input tap $xy; fi; return 0; fi
    if [ "$attempt" -gt 2 ]; then local w h from to; read -r w h < <(adb shell wm size | tail -1 | grep -o "[0-9]*x[0-9]*" | tr x " "); from=72; to=38; if [ "$attempt" -gt 5 ]; then from=38; to=72; fi; adb shell input swipe $((w/2)) $((h*from/100)) $((w/2)) $((h*to/100)) 300; fi
    sleep 2
  done
  echo "UI control not found: $1" >&2; return 1
}
fact() { if [ "$2" = yes ]; then echo "BEHAVIOUR_OK $1"; else echo "BEHAVIOUR_FAILED $1"; fi; }
# Words really on screen, read once.
sees() { timeout 20s adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
  if adb exec-out cat /sdcard/ui.xml | sed 's/\xc2\xa0/ /g' | grep -qF "$1"; then echo yes; else echo no; fi; }
adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity"
sleep 5; shot 01-bienvenue
tap 'Activer ma protection'; sleep 15; shot 02-accueil
# Home has no bar: every other page carries a button back.
accueil() { for step in 1 2 3 4 5; do [ "$(sees 'Retour à')" = yes ] || return 0; adb shell input keyevent 4; sleep 1; done; }
fresh() { adb shell am force-stop "$pkg"; sleep 1; adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 6; }
tap 'Mettre en pause'; sleep 1; shot 03-pause; tap 'Annuler'
tap 'Réglages'; sleep 1; shot 04-reglages
tap 'Encore plus de publicités'; sleep 1; shot 05-bloquer-plus; tap 'Annuler'
tap 'Exceptions'; sleep 3; shot 06-exceptions-vides
tap 'Ajouter un site'; sleep 2; shot 07-ajouter-site; tap 'Adresse du site'; adb shell input text pas-un-site; sleep 1; tap 'Autoriser'; sleep 1; shot 07b-adresse-refusee; fact adresse-fausse-expliquee "$(sees 'comme exemple.fr')"
tap 'Adresse du site'; adb shell input keyevent 123; for i in $(seq 1 11); do adb shell input keyevent 67; done; adb shell input text exemple.fr; sleep 1; tap 'Autoriser'; sleep 3; fact site-ajoute "$(sees 'Retirer exemple.fr')"
tap 'Ajouter une application'; sleep 4; shot 08-applications; tap 'Chrome'; sleep 1; shot 08b-cochee
adb shell input keyevent 4; sleep 6; shot 09-exceptions; fact exceptions-reunies "$(if [ "$(sees 'Retirer exemple.fr')" = yes ] && [ "$(sees 'Retirer Chrome')" = yes ]; then echo yes; else echo no; fi)"
accueil; sleep 4; shot 10-accueil-application-exclue; if [ "$pkg" = fr.pepouz.app ]; then fact accueil-dit-l-exclusion "$(sees 'Sauf dans 1 application')"; tap 'Sauf dans 1 application'; else tap 'Réglages'; tap 'Exceptions'; fi; sleep 3
tap 'Retirer Chrome'; sleep 5; fact exclusion-retiree-d-un-geste "$(if [ "$(sees 'Retirer Chrome')" = no ]; then echo yes; else echo no; fi)"
accueil; sleep 3; fact accueil-sans-exclusion "$(if [ "$(sees 'Sauf dans')" = no ]; then echo yes; else echo no; fi)"
tap 'Réglages'; tap 'Un problème ?'; sleep 1; shot 11-probleme; tap 'La protection s’arrête toute seule'; sleep 1; shot 12-batterie; tap 'Annuler'
tap 'Un problème ?'; tap 'Autre chose : nous écrire'; sleep 1; shot 13-ecrire; adb shell input keyevent 4; sleep 1
tap 'À propos'; sleep 1; shot 14-a-propos; version="$(sed 's/\xc2\xa0/ /g' "$RUNNER_TEMP/access.xml" | grep -oE 'Version [0-9.]+[^"&]* bêta|Version [0-9.]+ bêta' | head -1)"
tap "$version"; for i in $(seq 1 18); do said="$(sees 'La recherche a')$(sees 'Aucune version publi')$(sees 'À jour, v')"; case "$said" in *yes*) break;; esac; sleep 4; done
shot 14b-recherche; fact mise-a-jour-dit-la-verite "$(case "$said" in *yes*) echo yes;; *) echo no;; esac)"
tap 'Sources et licences'; sleep 1; shot 15-sources; tap 'Notices techniques'; sleep 2; shot 15b-notices; accueil
adb shell cmd statusbar expand-notifications; sleep 2; shot 18-notification
# The real one-gesture pause: button of the notification, then the resumed state.
tap 'Mettre en pause'; sleep 5; adb shell cmd statusbar expand-notifications; sleep 2; shot 19-notification-pause
adb shell cmd statusbar collapse; sleep 1; fresh; shot 20-pause
adb shell "screenrecord --time-limit 25 --size 540x1170 /sdcard/motion.mp4" & film=$!
sleep 2; tap 'Reprendre'; sleep 12
# One protection switched off: Home says it and gives it back in one press.
tap 'Réglages'; tap 'Sites dangereux'; sleep 5; shot 21-reglage-coupe; accueil; sleep 2; shot 22-protection-limitee; fact menaces-coupees-dites "$(sees 'Les sites dangereux ne sont plus bloqués')"
wait "$film" || true; adb pull /sdcard/motion.mp4 "$RUNNER_TEMP/motion.mp4" > /dev/null || true
tap 'Mettre en pause'; sleep 1; night="$(if [ "$(adb shell date +%H | tr -dc 0-9 | sed 's/^0//')" -lt 5 ]; then echo 'Jusqu’à 8 h'; else echo 'Jusqu’à demain, 8 h'; fi)"; tap "$night"; sleep 6; shot 23-pause-demain; tap 'Reprendre'; sleep 10
tap 'Les bloquer à nouveau'; sleep 6; tap 'Réglages'; sleep 1; fact menaces-remises-d-un-geste "$(sees 'content-desc="Sites dangereux" checkable="true" checked="true"')"; accueil
tap 'Mettre en pause'; sleep 1; tap 'Arrêter la protection'; sleep 5; shot 24-arretee; fact arret-dit "$(sees 'Protection arrêtée')"; tap 'Activer ma protection'; sleep 12
# The opening from the icon, six times slower for this film only; first cold, then warm.
adb shell input keyevent 3; adb shell am force-stop "$pkg"; sleep 1; adb shell settings put global animator_duration_scale 6
adb shell "screenrecord --time-limit 30 --size 540x1170 /sdcard/opening.mp4" & film=$!
sleep 2; adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 9
adb shell input keyevent 3; adb shell am force-stop "$pkg"; sleep 1; adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 8
wait "$film" || true; adb shell settings put global animator_duration_scale 1; adb pull /sdcard/opening.mp4 "$RUNNER_TEMP/opening.mp4" > /dev/null || true
# A forced dark phone must not change the application.
adb shell cmd uimode night yes; sleep 4; fresh; shot 25-telephone-sombre; adb shell cmd uimode night no; sleep 3
adb shell cmd statusbar add-tile "$pkg/fr.pepouz.app.QuickTile" || true
adb shell cmd statusbar expand-settings; sleep 4; shot 26-reglages-rapides; adb shell cmd statusbar collapse; sleep 1
# Hardest honest case: a small phone (320 dp) with text twice as large, then ordinary text, then a tablet.
walk() { # prefix: Home, pause, settings, exceptions, adding a site, problem, about
  fresh; shot "$1-1accueil"; if tap 'Mettre en pause'; then sleep 1; shot "$1-2pause"; tap 'Annuler'; fi
  tap 'Réglages'; sleep 1; shot "$1-3reglages"; tap 'Exceptions'; sleep 3; shot "$1-4exceptions"; tap 'Ajouter un site'; sleep 2; shot "$1-5ajouter"; adb shell input keyevent 111; sleep 1
  fresh; tap 'Réglages'; tap 'Un problème ?'; sleep 1; shot "$1-6probleme"; tap 'Annuler'; tap 'À propos'; sleep 1; shot "$1-7apropos"; }
adb shell settings put system font_scale 1.5; sleep 4; walk 30-texte-grand
adb shell settings put system font_scale 2.0; adb shell wm size 720x1280; adb shell wm density 360; sleep 6; walk 31-petit-double
adb shell settings put system font_scale 1.0; sleep 5; walk 32-petit
adb shell wm size 1600x2560; adb shell wm density 320; sleep 6; walk 33-tablette
adb shell wm size 1080x2340; adb shell wm density 420; sleep 6; fresh
# Behaviour on a real Android, read from the system itself. One line per fact; a failure never hides the others.
tunnel() { for i in $(seq 1 "${1:-20}"); do if adb shell ip addr 2>/dev/null | grep -q '10\.231\.0\.1/'; then echo yes; return; fi; sleep 2; done; echo no; }
vpn_line() { adb shell dumpsys connectivity | tr -d '\r' | grep 'NetworkAgentInfo' | grep -E 'Transports: *[A-Z_|]*VPN' | tail -1; }
owner_uid() { vpn_line | grep -oE 'OwnerUid: *[0-9]+' | head -1 | tr -dc 0-9; }
# An empty reading is a failed measurement, never a success.
owned_by() { local o w; o="$(owner_uid)"; w="$(uid_of "$1")"; echo "OWNER $o EXPECTED $w" >&2; if [ -n "$o" ] && [ "$o" = "$w" ]; then echo yes; else echo no; fi; }
uid_of() { adb shell pm list packages -U "$1" | tr -d '\r' | grep "package:$1 " | sed 's/.*uid://'; }
windows() { adb shell dumpsys activity activities | grep -c "Hist .*$pkg/.*MainActivity" || true; }
# Weight and speed of the running application, with and without motion. Emulator figures: only the difference matters.
frames() { adb shell dumpsys gfxinfo "$pkg" reset > /dev/null; sleep 21; adb shell dumpsys gfxinfo "$pkg" | tr -d '\r' | grep -m 1 'Total frames rendered' | tr -dc 0-9; }
memory() { adb shell dumpsys meminfo "$pkg" | tr -d '\r' | grep -m 1 'TOTAL PSS' | awk '{print $3}'; }
starts() { for i in 1 2 3 4 5 6 7; do adb shell am start -S -W -n "$pkg/fr.pepouz.app.MainActivity" | tr -d '\r' | grep TotalTime | tr -dc 0-9; echo; sleep 4; done | sort -n | sed -n 4p; }
measures() {
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 3; accueil; sleep 4
  echo "MESURE animations=oui demarrage_ms=$(starts) images_en_21s=$(sleep 8; frames) memoire_kio=$(memory)"
  adb shell settings put global animator_duration_scale 0; sleep 2
  echo "MESURE animations=non demarrage_ms=$(starts) images_en_21s=$(sleep 8; frames) memoire_kio=$(memory)"; adb shell settings put global animator_duration_scale 1
  adb shell input keyevent 3; sleep 20; echo "MESURE arriere_plan memoire_kio=$(memory)"
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 3
}
# Read first, then search: a reader that closes the pipe early would turn a success into a failure.
resolves() { local said; said="$(adb shell ping -c1 -W1 "$1" 2>&1 | tr -d '\r')"; if grep -qE '^PING .*\([0-9a-f.:]+\)' <<< "$said"; then echo yes; else echo no; fi; }
retry_name() { for i in $(seq 1 "$2"); do [ "$(resolves "$1")" = yes ] && { echo yes; return; }; sleep 2; done; echo no; }
names() {
  fact "$1-site-ouvert" "$(retry_name www.wikipedia.org 8)"
  for ad in googleads.g.doubleclick.net pagead2.googlesyndication.com ad.doubleclick.net; do fact "$1-bloque-$ad" "$(if [ "$(resolves "$ad")" = no ]; then echo yes; else echo no; fi)"; done
}
# Administrator rights of the disposable emulator, only to damage the private files and to kill the process.
damage() {
  adb root > /dev/null 2>&1 || true; sleep 4; adb wait-for-device; if [ "$(adb shell id | grep -c 'uid=0')" = 0 ]; then echo "SANS_DROITS"; return; fi
  old="$(adb shell pidof "$pkg" | tr -d '\r')"; adb shell am kill-all > /dev/null; adb shell kill -9 "$old"; sleep 2; adb shell cmd jobscheduler run -f "$pkg" 16; fact garde-remet-la-protection "$(tunnel 20)"
  # The phone's date: a two second correction, then forty days ahead, then right again, without restarting anything.
  adb shell settings put global auto_time 0; now="$(adb shell date +%s | tr -dc 0-9)"; adb shell date -u @"$((now-2))" > /dev/null; sleep 3; names horloge-corrigee
  adb shell date -u @"$((now+40*86400))" > /dev/null; sleep 12; echo "DATE_FAUSSE publicite-ouverte=$(resolves cm.g.doubleclick.net)"; fact date-fausse-site-ouvert "$(retry_name www.debian.org 8)"
  adb shell date -u @"$((now+25))" > /dev/null; adb shell settings put global auto_time 1; sleep 75; names date-retablie
  adb shell am force-stop "$pkg"; sleep 1
  for f in $(adb shell find "/data/data/$pkg/files" -name 'advertising-feed.bin' | tr -d '\r'); do echo "ABIME $f"; adb shell "echo abime > $f"; done
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; fact protection-apres-fichier-abime "$(tunnel 20)"; sleep 10; names filtre-abime
}
behaviour() {
  fact protection-active-avant "$(tunnel 10)"
  # The renewal jobs must stay startable while the protection runs: no condition on a network Android would never grant.
  sleep 5; jobs="$(adb shell dumpsys jobscheduler | tr -d '\r' | awk '/^  JOB #/{on=index($0,"'"$pkg"'/")>0} /^  [A-Z].*:$/{on=0} on')"
  echo "TACHES $(grep -c 'JOB #' <<< "$jobs") RESEAU_ATTENDU $(grep -c 'Unsatisfied constraints:.*CONNECTIVITY' <<< "$jobs")"
  fact renouvellement-possible-sous-protection "$(if [ "$(grep -c 'JOB #' <<< "$jobs")" -ge 2 ] && ! grep -q 'Unsatisfied constraints:.*CONNECTIVITY' <<< "$jobs"; then echo yes; else echo no; fi)"
  # Encrypted DNS must reuse its connection: one new connection per request would cost time and battery.
  https() { adb shell cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$3 ~ /:01BB$/ {print $2}' | sort -u; }
  https > "$RUNNER_TEMP/https0"; for i in $(seq 1 12); do adb shell ping -c1 -W1 "mesure$i$RANDOM.example.com" > /dev/null 2>&1 || true; done
  https > "$RUNNER_TEMP/https1"; echo "HTTPS_NOUVELLES_CONNEXIONS $(comm -13 "$RUNNER_TEMP/https0" "$RUNNER_TEMP/https1" | wc -l) POUR_12_DEMANDES (avant $(wc -l < "$RUNNER_TEMP/https0"))"
  # What the user really gets: ordinary names open, advertising and threat names do not.
  names normal-et-publicite
  if [ "$pkg" = fr.pepouz.app ]; then
    said="$(adb shell ping -c1 -W1 malware.testcategory.com 2>&1 | tr -d '\r' | head -1)"; fact menace-de-demonstration-bloquee "$(case "$said" in *'(0.0.0.0)'*|*nknown*|*'127.0.0.1'*) echo yes;; *) echo no;; esac)"; echo "MENACE_DEMO $said"
  fi
  # A provider chosen by name in Android's "private DNS": the phone must keep its Internet, and the page must say why.
  adb shell settings put global private_dns_specifier dns.google; adb shell settings put global private_dns_mode hostname; sleep 12
  fact dns-prive-laisse-internet "$(retry_name www.gnu.org 12)"; fact dns-prive-retire-le-tunnel "$(if [ "$(tunnel 1)" = no ]; then echo yes; else echo no; fi)"
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 4; accueil; sleep 2; shot 47-dns-prive; fact dns-prive-explique "$(sees 'Le DNS privé du téléphone')"
  adb shell cmd statusbar expand-notifications; sleep 2; shot 48-dns-prive-notification; adb shell cmd statusbar collapse; sleep 1
  adb shell settings put global private_dns_mode opportunistic; adb shell settings delete global private_dns_specifier > /dev/null
  fact dns-prive-retour-tout-seul "$(tunnel 20)"; sleep 8; names apres-dns-prive
  # Android 16 no longer restarts a killed service: the quarter-hour job must do it.
  echo "TACHE_GARDE $(adb shell dumpsys jobscheduler | tr -d '\r' | grep -c "$pkg/fr.pepouz.app.RefreshJob" || true)"
  line="$(vpn_line)"; echo "VPN_LINE ${line:0:900}"
  if [ -z "$line" ]; then adb shell dumpsys connectivity | grep -m 6 'VPN' | cut -c1-600; fi
  fact wifi-non-compte-comme-limite "$(if grep -q 'NOT_METERED' <<< "$line"; then echo yes; else echo no; fi)"
  adb shell input keyevent 3; sleep 2; adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 2; adb shell input keyevent 3; sleep 1
  adb shell cmd statusbar expand-notifications; sleep 2; tap 'Pépouz’ vous protège' || tap 'Protection limitée' || true; sleep 4; adb shell cmd statusbar collapse; sleep 1
  echo "WINDOWS $(windows)"; fact une-seule-fenetre "$(if [ "$(windows)" = 1 ]; then echo yes; else echo no; fi)"
  adb shell input keyevent 3; adb install -r "$apk" > /dev/null; sleep 12
  fact protection-revenue-apres-mise-a-jour "$(tunnel 20)"
  adb shell am force-stop "$pkg"; sleep 4
  fact arret-force-observe "$(if [ "$(tunnel 1)" = no ]; then echo yes; else echo no; fi)"
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; fact protection-revenue-a-l-ouverture "$(tunnel 20)"
  sleep 4; accueil
  if [ -n "${PEPOUZ_OTHER_APK:-}" ]; then
    other=fr.pepouz.app.experimental; adb install "$PEPOUZ_OTHER_APK" > /dev/null
    adb shell appops set "$other" ACTIVATE_VPN allow; adb shell pm grant "$other" android.permission.POST_NOTIFICATIONS
    tap 'Mettre en pause'; tap '15 minutes'; sleep 4
    adb shell am start -W -n "$other/fr.pepouz.app.MainActivity" > /dev/null; sleep 4; tap 'Activer ma protection'; sleep 12
    fact autre-vpn-en-place "$(owned_by "$other")"
    adb shell input keyevent 3; sleep 920
    fact fin-de-pause-respecte-l-autre-vpn "$(owned_by "$other")"
    adb shell cmd statusbar expand-notifications; shot 41-autre-vpn; adb shell cmd statusbar collapse
    adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 4; shot 42-autre-vpn-accueil
    fact ouverture-respecte-l-autre-vpn "$(owned_by "$other")"
    tap 'Activer ma protection' || tap 'Réessayer' || true; sleep 12
    fact geste-explicite-reprend-la-place "$(owned_by "$pkg")"
    adb uninstall "$other" > /dev/null || true
  fi
  # Stop, then start again before Android has finished closing the old tunnel.
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 3; accueil; sleep 3
  only_locate=1 tap 'Mettre en pause' || true; button="$last_xy"; tap 'Mettre en pause' || true; sleep 1; only_locate=1 tap 'Arrêter la protection' || true; stop="$last_xy"
  adb shell "input tap $stop; input tap $button; input tap $button; sleep 0.3; input tap $button"; sleep 4; shot 43-activer-juste-apres
  fact activer-juste-apres-un-arret "$(tunnel 10)"
  # The notification must appear when the permission arrives while the protection is already running.
  adb shell pm revoke "$pkg" android.permission.POST_NOTIFICATIONS || true; sleep 3
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; fact protection-sans-notification "$(tunnel 15)"; sleep 4
  adb shell input keyevent 3; adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS; sleep 2
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 4
  adb shell dumpsys notification --noredact | grep "NotificationRecord.*pkg=$pkg " | head -3 || true
  fact notification-apres-autorisation "$(if adb shell dumpsys notification | grep -q "NotificationRecord.*pkg=$pkg .*id=1 "; then echo yes; else echo no; fi)"
  measures || true
  # A crash or an unanswered start would be recorded by Android, whatever the screens show.
  crashes="$(adb logcat -d -b crash | grep -c "$pkg" || true)"; echo "CRASHES $crashes"; adb logcat -d -b crash | tail -30
  fact aucun-plantage "$(if [ "$crashes" = 0 ]; then echo yes; else echo no; fi)"
  if [ "$pkg" = fr.pepouz.app ]; then
    # "Always-on VPN" chosen in Android while the protection is off, then a real restart of the phone.
    accueil; tap 'Mettre en pause'; sleep 1; tap 'Arrêter la protection'; sleep 5
    fact arret-demande-respecte "$(if [ "$(tunnel 1)" = no ]; then echo yes; else echo no; fi)"
    adb reboot; sleep 25; adb wait-for-device; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 30
    fact arret-conserve-apres-redemarrage "$(if [ "$(tunnel 1)" = no ]; then echo yes; else echo no; fi)"
    adb shell settings put secure always_on_vpn_app "$pkg"; adb shell settings put secure always_on_vpn_lockdown 0
    adb reboot; sleep 25; adb wait-for-device; for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
    fact vpn-permanent-demarre-la-protection "$(tunnel 30)"
    adb shell settings delete secure always_on_vpn_app; adb shell settings delete secure always_on_vpn_lockdown
    adb shell settings put global window_animation_scale 0; adb shell wm size 1080x2340; adb shell wm density 420; sleep 3
    echo "APRES_REDEMARRAGE $(adb shell dumpsys window | tr -d '\r' | grep -m 2 -E 'mCurrentFocus|isKeyguardShowing' | tr '\n' ' ')"
    adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard; sleep 3
    adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 5; shot 44-apres-redemarrage
    echo "APRES_DEVERROUILLAGE $(adb shell dumpsys window | tr -d '\r' | grep -m 1 mCurrentFocus)"
    damage
    crashes="$(adb logcat -d -b crash | grep -c "$pkg" || true)"; fact aucun-plantage-apres-redemarrage "$(if [ "$crashes" = 0 ]; then echo yes; else echo no; fi)"
  fi
}
behaviour || echo BEHAVIOUR_FAILED interrompu
# From here a missing control is reported, and the screens are always delivered.
set +e
adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 3; accueil
if [ "$pkg" != fr.pepouz.app ]; then # demonstration build only: show the honest failure screen
  adb shell am force-stop "$pkg"; sleep 1
  adb shell "run-as $pkg sed -i 's#</map>#<string name=\"vpn_error\">Essai</string></map>#' shared_prefs/bp.xml" || true
  adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity"; sleep 3; shot 40-indisponible
fi
adb shell input keyevent 3; sleep 2; adb shell input swipe 540 1900 540 500 300; sleep 2; shot 50-icone
if ! command -v montage > /dev/null; then sudo apt-get update -qq; sudo apt-get install -y -qq imagemagick > /dev/null; fi
montage "$out"/*.png -resize 400x -tile 6x -geometry +12+12 -background '#808080' "$out/pepouz-ecrans.png"
# Public demonstration screens only; lets a reviewer read the sheet from the job log.
convert "$out/pepouz-ecrans.png" -quality 86 "$RUNNER_TEMP/sheet.jpg"
echo PEPOUZ_SHEET_BEGIN; base64 -w 1000 "$RUNNER_TEMP/sheet.jpg"; echo PEPOUZ_SHEET_END
# Motion review: only frames that differ from the previous one.
for film in motion opening; do
  [ -s "$RUNNER_TEMP/$film.mp4" ] || continue
  command -v ffmpeg > /dev/null || sudo apt-get install -y -qq ffmpeg > /dev/null || true
  rm -rf "$RUNNER_TEMP/frames"; mkdir -p "$RUNNER_TEMP/frames"
  ffmpeg -v error -i "$RUNNER_TEMP/$film.mp4" -vf "select='gt(scene,0.0008)',scale=150:-1" -vsync vfr -frames:v 180 "$RUNNER_TEMP/frames/%03d.png" || true
  if ls "$RUNNER_TEMP/frames"/*.png > /dev/null 2>&1; then
    montage "$RUNNER_TEMP/frames"/*.png -tile 15x -geometry +3+3 "$RUNNER_TEMP/$film.jpg"
    echo "PEPOUZ_${film^^}_BEGIN"; base64 -w 1000 "$RUNNER_TEMP/$film.jpg"; echo "PEPOUZ_${film^^}_END"
  fi
done
# The previous version and this one, installed in turn on the same emulator, twice: is anything heavier or slower?
if [ -n "${PEPOUZ_PREVIOUS_APK:-}" ]; then
  for pass in 1 2; do for which in avant maintenant; do
    file="$apk"; [ "$which" = maintenant ] || file="$PEPOUZ_PREVIOUS_APK"
    adb uninstall "$pkg" > /dev/null || true; adb install "$file" > /dev/null
    adb shell appops set "$pkg" ACTIVATE_VPN allow; adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
    adb shell am start -W -n "$pkg/fr.pepouz.app.MainActivity" > /dev/null; sleep 5; tap 'Activer ma protection' || true; sleep 20
    m="$(starts || true)"; sleep 10; echo "COMPARAISON $pass $which octets=$(stat -c %s "$file") demarrage_ms=$m memoire_kio=$(memory || true)"
  done; done
fi
