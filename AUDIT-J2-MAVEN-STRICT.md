# J2 — recette Maven stricte

Base CI84 857532c4241274afe5845115931afc6f761091a6, huit jobs et 336 tests FL réussis. Métadonnées temporaires non approuvées, empreinte épinglée, 539/539, cache Gradle neuf, vérification stricte, quatre ABI CI84, aucun secret.

Tentative 1 : run 48108662109, opt-in expérimental absent ; corrigé dans 4fc487ddde99ef38c8c7e2d2f80f06b87319d33d. Tentative 2 : run 48111600601, HTTP 429 Maven Central sur kotlin-stdlib 2.2.0 POM, 54 autres échecs de même cause ; aucune divergence SHA-256 rapportée, compilation interrompue. Le rapport d'erreur doit désormais être exporté même en échec, avec le code de sortie préservé par pipefail. Pas de contournement de limitation, pas de relance automatique, pas de miroir ajouté. Ajout des contrôles de taille et alignement de la release non signée. Nouvelle tentative isolée à vérifier. Aucune approbation automatique, publication ou modification Android.
