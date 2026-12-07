# Audit 21f79 — délégation de clé raccordée à l'amorçage, chaîne de production des listes

Base 21f78. Jalon 1/4, bloc A. Aucun push.

## Réalisé
- `DelegatedTrust` : certificat de délégation accepté conservé par famille, revérifié par la racine à chaque lecture (jamais cru depuis le disque), série uniquement croissante, certificat de l'APK utilisé seulement tant qu'aucun plus récent n'est accepté, refus d'un certificat expiré remplacé par un plus ancien, fichier altéré ou trop grand refusé ; **rotation** de clé conservant le plancher anti-retour via `SecurityFeedStore.migrateFrom` (nouvelle clé obligatoire, séquence supérieure, échec = ancienne clé conservée). 18 assertions.
- `SignedFeedBootstrap` : mode délégué (`Profile.delegated`, empreinte de la racine figée à la compilation, `signed-<famille>-root.der` + `signed-<famille>-delegation.txt`), mêmes modes pour les deux familles, racines distinctes ; mode direct historique inchangé. Bootstrap 95 assertions (+9) : amorçage complet, flux signé par la racine refusé, modes mixtes, racine partagée, mauvaise empreinte, délégation expirée, étrangère ou d'une autre famille refusées.
- `produce-signed-feeds.py` : production automatique d'une famille à partir des sources AR-2, retrait compté des suffixes publics, exceptions, bornes, garde de variation (25 %), séquence, expiration 72 h, corps publié avant le manifeste, signature par la clé déléguée seulement ; 2 tests (publication vérifiée par `verify-security-distribution.py`, inchangé, re-signature, refus variation/taille/syntaxe/chevauchement, paire publiée intacte après refus).
- `infrastructure/feed-pipeline` : workflow planifié toutes les 6 h pour le dépôt `pepouz-listes` (action épinglée par SHA, clés en secrets avec umask 077, téléchargements HTTPS bornés, refus global si une source manque) et `sources.json` (URL à confirmer au premier passage G3). Non poussé.

## Preuves
Campagne hôte 25/26 (échecs identiques hérités). Délégation 1 184 + confiance 18 + interop OpenSSL ; bootstrap 95 ; production 2/2 ; YAML/JSON validés.

## Limites et suite
- **Renouvellement en ligne du certificat de délégation non encore raccordé à la maintenance** : sans lui, une délégation (≤ 90 jours) exigerait une mise à jour d'APK. Prochain chantier.
- Aucune ancre réelle (G2), aucun dépôt ni Pages (G3) : `APPROVED` reste `null`, aucun E levé. Matrice P74/M22/E9/V7 inchangée.
