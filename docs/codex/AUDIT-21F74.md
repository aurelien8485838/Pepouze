# Audit 21f74 — stockage durable et consentement durable des rapports de panne (J1.10)

Base : sources 21f73 du dossier de reprise (empreintes SHA256SUMS conformes), commit local de comparaison `base 21f73`. Le label 21f74 n’est pas un SHA distant. Jalon 1/4, chantier 5/5, bloc C.

## Dépôt distant (lecture seule, `git ls-remote`, 7 décembre 2026)
- `codex/preparation-1.9.6` (stable) : 9e0ab33e49e714443559ada06283daa04d117543 — conforme au référentiel.
- `main` : 60dde2099acbfca7a2f6b6d26fac3000894bfee3 — conforme.
- `codex/experimental-dns-21f23` (copie expérimentale historique) : 8349c0b444ba2bf4a0f2b76e37c85130e1e21709. Les sources 21f7x ne sont pas poussées ; ce SHA ne prouve rien pour 21f74.
- API GitHub non disponible dans cette session (403) ; aucune modification distante.

## Changements
1. `CrashWindowFile` (nouveau) : stockage privé durable de la fenêtre de consentement. Enregistrement binaire fixe de 69 octets (magique `PCR1`, format 1, type, version, consentement, borne consommée, portée) scellé par SHA-256. Publication par fichier temporaire synchronisé puis renommage atomique dans le même répertoire, puis synchronisation du répertoire ; un lecteur voit l’ancien ou le nouvel enregistrement complet, jamais un état partiel. Retrait = tombe explicite ; si elle échoue (disque plein), suppression du fichier (absence = jamais consenti), avec vérification d’absence. Tout contenu inconnu, étranger, tronqué, altéré, de format futur ou issu de l’ancien format texte est refusé (aucune migration implicite vers un consentement). Verrou de processus partagé, nettoyage des temporaires à l’initialisation. Opérations disque injectables uniquement pour les essais de panne.
2. `CrashRecovery` (étendu, comportement historique inchangé) : « portée » = empreinte SHA-256 tronquée du schéma, du destinataire et de la politique de conservation (`scopeOf`). Nouveau `resume(now)` : un nouveau processus restaure le consentement explicite antérieur **uniquement** si un transport existe et si la portée qualifiée (non nulle) est identique. Écart de portée, recul d’horloge ou état invalide : consentement effacé (échec fermé). Mise à jour de l’APK : consentement conservé, nouvelle fenêtre (aucun événement de l’ancienne version). `status()` OFF/ON/FAULT : un retrait non confirmé est présenté comme défaut, jamais comme retrait. Un retrait confirmé lève un défaut antérieur. `recover` vérifie aussi la portée sur disque. Portée 0 = mode historique par processus, jamais de reprise.
3. `AndroidCrashHistory` (nouveau) : source Android 11+ (API 30) `getHistoricalProcessExitReasons(package, 0, 64)`, ne lit que le motif numérique et l’horodatage. Aucune trace, description, nom de processus, mémoire, gestionnaire global ni travail disque/réseau sur un fil en panne. API 26–29 : indisponible (exception), l’option ne doit pas être proposée — limitation à arbitrer (AR-4c).
4. Garde de non-activation étendue (`test-experimental-privacy.py`) : aucun composant d’exécution ne référence `CrashWindowFile`, `AndroidCrashHistory` ni l’API d’historique ; API interdites vérifiées dans les deux nouvelles classes. Rien n’est raccordé à Android tant qu’aucun destinataire n’est qualifié.
5. `scripts/test-crash-durable.sh` (appelé par `scripts/test.sh`) et `scripts/mutate-crash-durable.py`.

## Preuves (JDK 21 `--release 17`, Python 3.13, cet environnement)
| Preuve | Résultat |
|---|---|
| `CrashRecoveryTest` historique | 38 assertions, inchangé, OK |
| `CrashWindowFileTest` (fichiers réels) | 664 assertions OK : aller-retour, tombe, 552 inversions de bit, troncatures/extensions, formats futur/étranger/ancien, interruption avant renommage, temporaires orphelins, disque plein, double échec, suppression fictive, échec fsync données/répertoire, 6 fils × 150 opérations sur 2 instances sans lecture invalide |
| `CrashDurableConsentTest` | 62 assertions OK : redémarrages simulés, absence de lecture avant consentement, consommation durable, échec transport sans renvoi, échec commit sans envoi, mise à jour/rétrogradation, changement de destinataire/schéma/conservation, mode historique, recul d’horloge, corruption, retrait (normal, disque plein, double échec, reprise), historique ambigu, 4 fils concurrents |
| `AndroidCrashHistoryTest` (doubles hôtes `tests/host-crash`, pas le SDK) | 24 assertions OK : API 26–29 sans appel système, paquet/pid/borne, aucun accès interdit, liste nulle/trop longue/élément nul, SecurityException, chaîne complète jusqu’à la charge utile validée par `CrashReportTransport.valid` |
| Mutations | 27 mutations, 26 tuées. Survivant : suppression du `fsync` réel dans l’implémentation système (non observable sans coupure d’alimentation ; revue de code) |
| Campagne hôte complète (26 suites) | 25 succès, base 21f73 vierge identique (voir journaux). Échec commun : `test-android-privacy.py` autonome = garde de la **stable** (manifeste sans démarrage, `static final runtime`), non exécutée par la CI candidate qui utilise la sous-classe expérimentale (succès) ; déjà présent en 21f60 |
| `test-large-signed-feed.py` | Échec initial environnemental (`/usr/bin/time` absent) ; utilitaire installé, puis code 0 sur base et 21f74 (150 000 + 100 000 entrées, RSS max 122 468 Kio) |
| Rust `cargo test --locked` (hôte x86_64) | 7/7 OK. Quatre ABI Android non compilées (NDK absent) |

## Limites
- Aucune compilation Android : le SDK, Google Maven et Maven Central sont inaccessibles depuis cet environnement. L’adaptateur est vérifié contre des doubles minimaux, pas contre `android.jar`. `FileChannel.open(répertoire)` doit être vérifié sur appareil API 26 et récent (jalon 3) ; en cas d’échec, l’écriture est refusée (échec fermé, fonction inopérante, jamais permissive).
- Durabilité face à une coupure d’alimentation : cohérence garantie (renommage atomique), dernier état éventuellement perdu. Conséquences acceptées : rapport minimal renvoyé une seconde fois, ou retrait perdu puis réaffiché comme actif par `status()` au démarrage.
- Retrait en double échec disque : refusé, présenté comme non confirmé ; le consentement peut subsister sur disque et sera réaffiché.
- Q78/A06/A07 restent **E** : pas de destinataire qualifié, pas d’écran de consentement raccordé, pas de serveur ni de preuve de conservation ≤30 jours. Le client est prêt et inactif.

Aucun push, aucune publication, aucune signature de diffusion. Arbitrages groupés : `ARBITRAGES-21F74.md`.
