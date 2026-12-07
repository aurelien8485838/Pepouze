# Audit 21f77 — arbitrages AR-1 à AR-7 tranchés par délégation du PO et mis en œuvre

Base 21f76. Décisions : DECISIONS-21F77.md. Gestes réservés au PO : ACTIVATION-PO-21F77.md. Aucun push.

## Réalisé
- AR-1 (c) : `SigningKeyDelegation` (certificat canonique, ≤ 90 jours, série croissante = révocation, clé déléguée RSA 2048–4096 distincte de la racine, famille épinglée) ; outil hors ligne `delegate-signing-key.py` (OpenSSL). 1 184 assertions Java dont toutes les altérations d'un octet, chaîne délégation → manifeste via le chemin existant inchangé, interopérabilité Python/OpenSSL → Java (acceptation, famille, expiration, 91 jours, écrasement, auto-délégation).
- AR-4 (i) : récepteur `infrastructure/crash-worker` (Worker + KV, expiration native 29 jours, schéma fermé identique au client et au collecteur, 204 sans corps, aucune IP, en-tête ni journal), 5 tests Node. Exemple de configuration sans secret.
- AR-7 : libellés d'état et de notification sans jargon, gardes anti-jargon remplaçant les textes figés.
- AR-2, AR-3, AR-5, AR-6 : décidés ; mise en œuvre dépendante d'un geste PO (G1–G5) ou de l'activation H4 (AR-5).
- Vérification : abuse.ch exclu (conditions d'usage mises à jour en octobre 2026, redistribution non établie).

## Preuves
Campagne hôte 25/26 (échecs identiques hérités de la garde stable). UI 110, confidentialité 54, branding OK. Matrice P72/M24/E9/V7 (Q60 promu ; Q67 maintenu M, libellés DNS d'onglets ordinaires restants).

## Limites
Pas de compilation Android. Clés, dépôt, Pages et Worker non créés : aucun E levé, la clôture du jalon 1 dépend des gestes G1–G4 puis des preuves d'exécution.
