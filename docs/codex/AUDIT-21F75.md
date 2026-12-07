# Audit 21f75 — contre-audit des 37 M et corrections locales (Q36, Q60, Q74)

Base : 21f74 (patch 21f73→21f74 livré, SHA-256 189a4998…). Patch 21f75 relatif à 21f74. Jalon 1/4, chantier 5/5, bloc D (contre-audit). Aucun push.

## Défauts trouvés et corrigés
1. **Q74 — notification sonore** : le canal « updates » était créé en `IMPORTANCE_DEFAULT` sans `setSound(null)` ; Android joue alors le son par défaut. Android fige le son d'un canal à sa création : nouveau canal `updates_silent` sans son, vibration ni lumière, canal « vpn » rendu explicitement silencieux, suppression de l'ancien canal (échec toléré), notification de mise à jour sur le nouveau canal.
2. **Q60/Q67 — erreur technique affichée** : un échec de démarrage enregistrait `e.getClass().getSimpleName()`, affiché sur l'accueil sous la forme « Erreur VPN : IllegalStateException », sans action. Les autres causes étaient des textes libres techniques. `ProtectionError` (6 codes fermés, préférence `vpn_error` conservée, valeurs antérieures converties, noms d'exception jamais réaffichés) et `ProtectionErrorText` (6 messages courts au vouvoiement avec action). `DnsVpn`, `MainActivity` et `BootReceiver` n'écrivent plus que des codes.
3. **Q36 — aucune aide batterie** : `BatteryHelp` + aide conditionnelle sur l'accueil lorsque Android 9+ signale une restriction d'arrière-plan réelle (`ActivityManager.isBackgroundRestricted`, aucune permission) et que la protection est demandée ; lecture à chaque reprise, bouton vers les réglages de l'application. Aucune demande d'exemption batterie, aucune supposition sur les constructeurs.

## Contre-audit
`CONTRE-AUDIT-M-21F75.md` : classement individuel des 37 M. Promotions M→P avec preuve source : Q36, Q55, Q56, Q69, A03, Q74. Q60 corrigé mais maintenu M (jargon validé, AR-7). Matrice **P65/M31/E9/V7**. Nouvel arbitrage AR-7 (libellés validés contenant du jargon).

## Preuves (cet environnement)
| Preuve | Résultat |
|---|---|
| `ProtectionUiTest` (doubles hôtes `tests/host-ui`, pas le SDK) | 77 assertions OK |
| `BootReceiverTest` | 88 OK ; assertions renforcées (codes exacts au lieu de « contient Reprise ») |
| `test-ui-policy.py` | 107 tests OK (+2 : vocabulaire fermé, aide batterie ; garde des canaux renforcée ; régions annoncées 11→12 avec garde de changement) |
| Mutations Q60/Q74/Q36 | 18/18 tuées (`mutate-protection-ui.py`) |
| Analyse syntaxique des 95 sources Java (javalang) | 0 échec — **pas une compilation** |
| Campagne hôte complète | voir journaux `campaign-21f75` |

## Limites
Aucune compilation Android : `MainActivity`, `DnsVpn` et `Notifications` ne sont vérifiés que par analyse syntaxique, doubles et gardes statiques ; les API utilisées (`isBackgroundRestricted` API 28, `ACTION_APPLICATION_DETAILS_SETTINGS`, `Uri.fromParts`, `NotificationChannel.setSound/enableVibration/enableLights`, `deleteNotificationChannel`) existent dans l'API Android cible. Aucune copie non officielle d'`android.jar` n'a été utilisée. La suppression de l'ancien canal efface les réglages de notification de mise à jour personnalisés par l'utilisateur (conséquence assumée de Q74). Compilation, Lint et recette : AR-6, jalons 2–3.
