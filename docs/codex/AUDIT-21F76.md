# Audit 21f76 — écarts locaux du jalon 1 : alertes, conflit VPN, VPN permanent, contournement DNS privé

Base : 21f75 (patch 21f75 SHA-256 b95e63b4…). Patch 21f76 relatif à 21f75. Jalon 1/4, chantier 5/5. Aucun push.

## Défauts trouvés et corrigés
1. **Q28 — conflit VPN silencieux** : `onRevoke` (une autre application VPN prend le relais, ou l'autorisation est retirée) arrêtait durablement la protection sans explication ; l'accueil affichait seulement « Protection arrêtée ». Désormais : code fermé `VPN_REVOKED`, accueil « Filtrage indisponible » avec explication courte (un seul VPN à la fois) et bouton « Réessayer » qui redemande l'autorisation ; jamais de redémarrage automatique contre l'autre VPN. L'état incident affiche désormais la cause précise (`ProtectionErrorText.incident`), le texte générique validé seulement pour une cause inconnue.
2. **Q72/Q19/Q73 — aucune politique d'alerte** : `AlertPolicy`. Blocages toujours silencieux (aucune notification par domaine, menace ou publicité ; garde sur `DnsPolicy`, `Resolver`, `RuleRuntime`, `SecurityRulePublication`, `FilterIndex` et la boucle du tunnel). Une notification unique, silencieuse (canal `alerts` sans son, vibration ni lumière), seulement quand la protection s'est arrêtée sans l'utilisateur et demande une action : autorisation retirée, reprises épuisées, échec de démarrage, échec du redémarrage automatique au démarrage du téléphone ou après la pause. Retirée dès que la protection fonctionne. Pas de notification pour un choix fait application ouverte (message à l'écran).
3. **Q32/Q30 — VPN permanent non recommandé dans le parcours** : `AlwaysOnTip`, conseil court sur l'accueil seulement quand la protection fonctionne, masqué définitivement par l'utilisateur ou dès qu'Android 10+ confirme le VPN permanent (`isAlwaysOn`). Il ne recommande jamais « Bloquer les connexions sans VPN », qui empêcherait la pause. Pas de seconde carte : la carte d'état unique validée est conservée.
4. **Q26 — contournement par le « DNS privé » strict** : en mode strict (nom de fournisseur saisi), Android envoie les requêtes chiffrées directement à ce fournisseur ; rien n'était détecté et l'accueil pouvait afficher « Vous êtes protégé » à tort. `PrivateDnsCheck` + rappel réseau existant (le moteur est exclu du VPN, il observe le réseau physique) via `LinkProperties.getPrivateDnsServerName()` (API 28+, sans permission). Nouvel état `BYPASSED` : avertissement « Filtrage contourné », action (« Automatique »), notification permanente mise à jour, résumé positif impossible. Remis à zéro avec le tunnel. Les DNS chiffrés propres à une application restent indétectables sans interception (interdite) : limite documentée.

## Preuves (cet environnement)
| Preuve | Résultat |
|---|---|
| `ProtectionUiTest` (doubles hôtes) | 118 assertions OK |
| `HomeUiStateTest` historique étendu | 816 assertions OK (états 9→10, priorité du contournement exhaustive) |
| `BootReceiverTest` | 90 OK (alerte au démarrage vérifiée) |
| `test-ui-policy.py` | 110 tests OK (+3) |
| Mutations | 21 nouvelles, 21 tuées (alertes 9, conseil 5, contournement 7 — dont 1 initialement survivante, tuée après ajout de `HomeUiStateTest` aux étapes) ; exécutions par sous-ensemble, en plus des 18/18 de 21f75 |
| Analyse syntaxique des sources Java | 0 échec — pas une compilation |
| Campagne hôte complète | voir journaux `campaign-21f76` |

## Limites
Aucune compilation Android ni recette. La détection du DNS privé strict repose sur l'hypothèse, à confirmer en J3, que la propriété du réseau physique reflète le réglage global ; en cas d'écart sur un constructeur, l'état reste conservateur (non « protégé » seulement si détecté). `cargo audit` : installation refusée par le contrôle de sécurité de cet environnement ; audit RustSec confié à la CI (AR-6). Promotions M→P : Q19, Q26, Q28, Q32, Q72, Q73. Matrice **P71/M25/E9/V7**.
