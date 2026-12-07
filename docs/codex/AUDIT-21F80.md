# Audit 21f80 — renouvellement en ligne de la délégation de clé

Base 21f79. Jalon 1/4, bloc A. Aucun push.

## Réalisé
- Route fixe HTTPS du certificat de délégation par famille (`Profile.delegated(..., delegation, rootSha256)`), distincte des routes du corps et du manifeste.
- `SecurityFeedTransport.downloadDelegation` : route épinglée, sans redirection ni cache, `Age` contrôlé, taille ≤ 4 096 octets, en-tête attendu ; authentification par la racine dans `DelegatedTrust`.
- `SignedFeedBootstrap.renewDelegation` : UNCHANGED (certificat connu ou plus ancien), FAILED (réseau, certificat invalide, ou flux pas encore signé par la nouvelle clé : clé actuelle conservée), ROTATED (nouvelle clé adoptée avec un flux de séquence supérieure, plancher conservé par `migrateFrom`, certificat persisté). `DelegatedTrust.latest` fournit l'ancienne clé même expirée pour authentifier l'enregistrement existant.
- `Rules.maintainSigned` : renouvellement de la délégation avant la maintenance ordinaire ; une rotation reconstruit le moteur depuis la confiance persistée. Inactif tant que `APPROVED` vaut `null`.
- Le workflow `pepouz-listes` publie les certificats sur leurs routes fixes.

## Preuves
Bootstrap 109 assertions (+14 : rotation complète et reconstruction, certificat connu, hors ligne, falsifié, nouvelle clé annoncée avant le flux, ancien certificat de l'APK refusé après rotation, route partagée refusée) ; transport 9 ; garde de raccordement (confidentialité 56) ; mutations 10/10 tuées ; campagne hôte 25/26 (échecs identiques hérités).

## Limites
Pas de compilation Android. Activation : ancres réelles (G2), dépôt et Pages (G3). La procédure PO de renouvellement (série +1 avant 90 jours) est décrite dans ACTIVATION-PO-21F77.md. Matrice P74/M22/E9/V7 ; Q52 : révocation et rotation en ligne présentes dans les sources, promu P.
