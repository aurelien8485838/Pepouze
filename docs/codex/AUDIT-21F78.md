# Audit 21f78 — activation H4 (résolveur protecteur) avec repli explicite AR-5 (b)

Base 21f77. Jalon 1/4, bloc B. Aucun push.

## Réalisé
- Requêtes autorisées par le filtre local : envoyées au service Cloudflare antimalware (`security.cloudflare-dns.com`, H4 12/12 sur deux campagnes) quand la cyberprotection est choisie, sinon au profil standard historique. Route unique qualifiée, retentée une fois ; DNS4EU et tout autre fournisseur ne sont jamais substitués. Toute réponse valide du service protecteur (y compris un blocage ou un refus) est définitive et n'est jamais comptée comme décision locale.
- Exceptions de sécurité locales respectées en amont, avec la sémantique de suffixe du filtre, lues depuis le choix confirmé (valables même si la liste signée a expiré) : `SecurityExemptions`.
- Un `Resolver` par profil : caches et santé séparés ; une réponse protectrice n'est jamais servie à un domaine devenu exception ni après désactivation de la cyberprotection.
- AR-5 (b) : si le service protecteur ne répond pas, repli sur le profil standard dans le même budget borné (12 s), état `Net.ProtectiveStatus` levé et accueil « Cyberprotection réduite … La liste locale reste active. » ; état effacé à la réponse protectrice suivante et à la fermeture du tunnel ; une annulation n'est jamais transformée en repli.
- La signature historique de `DnsPolicy.resolveCurrent` est inchangée (profil standard) ; `DnsProfileTest` historique (72) inchangé : une première conception, qui ajoutait un profil à deux points d'accès identiques, violait son invariant et a été remplacée.

## Preuves
`ProtectiveRoutingTest` 24 assertions ; mutations 13/13 tuées (`mutate-protective-routing.py`) ; garde de production (confidentialité 55) ; campagne hôte 25/26 (échecs identiques hérités de la garde stable). Analyse syntaxique des sources Java : 0 échec.

## Limites
Pas de compilation Android ni de mesure : latence et taux de repli à mesurer en J3 (Q88). Couverture par catégorie (phishing, escroqueries) du service non démontrée : Q15/Q16 restent M. Matrice P74/M22/E9/V7 (Q14, Q47 promus).
