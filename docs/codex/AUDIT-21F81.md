# Audit 21f81 — derniers chantiers de code local du jalon 1

Base 21f80. Aucun push.

## Réalisé
- **Q67** : libellés courts des onglets ordinaires sans jargon (« Cyberprotection », « Demandes bloquées », « Sites autorisés : modifications non appliquées. », « Tester la cyberprotection ») ; garde anti-jargon étendue. « DNS » ne subsiste que dans les textes d'aide qui l'expliquent et dans le rapport technique exportable (libellés historiques conservés par décision de branding).
- **AR-2, attributions** : section « Listes utilisées » dans À propos (AdAway CC BY 3.0, HaGeZi GPL-3.0, transformations, dépôt public, liens des licences), affichée seulement lorsque les listes signées sont en service ; garde de cohérence avec `sources.json` ; `NOTICE.md` pour le dépôt `pepouz-listes` (copie de la GPL v3 à faire en G3).
- **AR-4, écran de consentement** : `CrashReportService` (propriétaire unique : fichier durable, portée schéma + destinataire + conservation, nettoyage des temporaires) et `CrashReportAndroid` (instance par processus) ; section « Rapports de panne » en mode avancé, affichée seulement si un destinataire qualifié existe et sous Android 11+ ; texte complet (but, champs, destinataire, IP visible non enregistrée, 29 jours, retrait, rapport envoyé non rappelable) ; activation par confirmation explicite ; état observé hors fil d'interface, défaut d'enregistrement jamais présenté comme retrait. Maintenance dans `RefreshJob`. `RECIPIENT = null` : rien n'est lu, proposé ni envoyé.

## Preuves
Service 35 assertions (inerte, consentement durable entre processus, envoi unique, changement de destinataire, retrait durable, défaut puis réparation, temporaires) ; mutations 8/8 tuées (après ajout d'un cas révélé par un survivant) ; UI 111, confidentialité 56 ; campagne hôte 25/26 (échecs identiques hérités).

## Limites
Pas de compilation Android. Avant de renseigner `RECIPIENT` (G4) : vérifier les conditions de journalisation de Cloudflare pour confirmer la phrase « n'est pas enregistrée ». Matrice P77/M19/E9/V7 (Q67, Q76 promus). **Le code local réalisable du jalon 1 est terminé** ; restent les gestes G1–G4 et les preuves d'exécution.
