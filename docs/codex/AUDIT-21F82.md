# Audit 21f82 — première CI Android sur le SHA exact de la candidate

Branche isolée `codex/experimental-21f81` (autorisation PO du 7/12/2026, sans fusion ni publication), base 8349c0b.
- Commit 21f81 : e821290a2622f06a16921c8319e34217de032004 — exécution 47813496787 : succès, mais `android-build` sauté (condition limitée à `codex/experimental-dns-21f23`).
- Commit 35e0e94559bce7fa827346d5c3db06eb781df0f7 (condition étendue à la branche candidate, garde ajoutée, publication toujours `if: false`) — exécution https://github.com/aurelien8485838/Pepouze/actions/runs/47814210653 : **succès**.

## Preuves lues dans les journaux de l'exécution 47814210653
- dependency-audit (cargo-audit versionné, chaîne d'approvisionnement), license-evidence, host-test : succès.
- android-native : 4 ABI (aarch64, armv7, i686, x86_64) compilées, bibliothèques de 219 751 à 271 541 octets.
- android-build : `scripts/test.sh` et suites hôtes complètes (dont délégation 1 184, confiance 18, routage protecteur 24, bootstrap 109, UI 111, confidentialité 56) ; `compileDebugJavaWithJavac`, `compileReleaseJavaWithJavac`, `lintDebug`, `lintRelease`, `assembleDebug`, `assembleRelease` : BUILD SUCCESSFUL ; zipalign 16 Ko vérifié (debug et release) ; apksigner v2 vérifié (signature de test) ; `check-tcp-apk.py` (bibliothèque native dans les 4 ABI) ; taille < 5 242 880 octets pour l'APK debug et l'APK release ; artefact de test 2 350 091 octets (APK + empreinte).
- release : sauté (verrou).

## Limites
Artefacts non téléchargeables depuis l'environnement de développement (hôte de stockage refusé) : taille exacte de l'APK et détail du rapport Lint non relevés ici, Lint sans échec bloquant. Avertissement CI : métadonnées Maven SHA-256 non approuvées (A-008 ouvert). Aucune recette physique. Code compilé pour la première fois depuis 21f74 : aucune erreur de compilation.
