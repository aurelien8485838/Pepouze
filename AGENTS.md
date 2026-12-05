# Pépouz' — consignes permanentes pour Codex

## Avant toute tâche
Lire `docs/codex/ETAT.md`, `docs/codex/FEUILLE-DE-ROUTE.md` et, selon le sujet, `docs/codex/HISTORIQUE.md`, les AUDIT-*.md et VALIDATION.md. Vérifier git status, branche, HEAD et état réel du distant avant modification. Le code et les preuves CI priment sur les résumés historiques. Signaler toute divergence. Répondre en français.

## Contraintes non négociables
- APK Android unique, universel (arm64-v8a, armeabi-v7a, x86, x86_64), package fr.bloquepub.app, dépôt aurelien8485838/Pepouze. Gratuit, sans root, compte, télémétrie, Google Play ou dépendance à Codex à l'exécution.
- Java Android natif et Rust/smoltcp/JNI ; minSdk 26. Conserver IPv4/IPv6, UDP/TCP, filtrage exact par suffixe et exceptions prioritaires, repli UDP visible. Ne pas introduire de contournement non filtré. Pas de MITM HTTPS ni promesse de blocage total ou anonymat.
- Préserver identité officielle Pépouz' Branding V2.8, ressources vectorielles verrouillées, accent aigu et apostrophe #14B8A6, slogan Naviguez l’esprit tranquille., palettes officielles clair/sombre et accessibilité ; voir docs/branding/V2.8/INTEGRATION.md. Les identifiants techniques historiques sont conservés.
- Textes visibles : simples, brefs, clairs, adaptés à un néophyte (mandat PO). Vouvoiement, verbes explicites, une idée par phrase, termes techniques expliqués ou réservés aux détails. Ne jamais raccourcir au détriment des limites, du consentement ou des conséquences d’une action.
- Diagnostics et endurance locaux, consentement aux tests réseau, aucun journal de domaines/adresses, aucune transmission automatique. Pas de nouvelles permissions/dépendances sans justification et accord. Ne jamais afficher secrets ou clés.
- Publication officielle verrouillée (`if: ${{ false }}`) jusqu'à autorisation explicite. Ne pas fusionner, pousser, publier, modifier secrets ou paramètres distants sans accord. Pas de force-push, reset destructif ou écrasement du travail utilisateur.

## Méthode de développement
Une version à la fois, changement minimal et justifié. Auditer d'abord la CI du commit exact : logs, assertions, RustSec, Lint XML, 4 ABI, signature, alignement, SHA-256 et poids réel. Ne pas contourner des contrôles pour rendre la CI verte. Vérifier les dépendances et actions via sources officielles, SHA complets et versions verrouillées. Pas de réassemblage IP non borné. Préserver les tests historiques et ajouter des régressions ciblées.

## Tests et livrables
Depuis la racine (Bash, Java 17+, Python 3.11+) :
- `bash scripts/test.sh`
- `python3 scripts/test-ci-checks.py`
- `python3 scripts/check-branding.py`
- `python3 scripts/test-supply-chain.py`
- `python3 scripts/check-supply-chain.py`
- Si disponibles, Rust/Cargo, SDK/NDK et Gradle selon `.github/workflows/android.yml` : tests --locked, JNI, build/Lint, cargo-audit, alignement et signature. Vérifier les versions réellement installées. Ne pas affirmer qu'un test absent a réussi.
- Vérifier `git diff --check`. Ajouter AUDIT-version.md et tests/protocole appropriés. Mettre à jour ETAT.md avec commit, preuves, limites, prochain jalon. Respecter versionName/versionCode et compatibilité d'installation.
- Fournir diff/patch Git et ZIP source sans .git, secrets, caches, artefacts de compilation ; vérifier application du patch sur base propre et intégrité ZIP. Ne pas fabriquer de lien APK ; extraire l'artefact CI réel si accessible. Laisser l'utilisateur valider les changements.

## Critères et limites
Objectifs provisoires : APK <5 Mio, PSS repos <50 Mio, activité <80 Mio, surcoût DNS médian <50 ms, reprise <10 s, écart batterie <2 points/24 h dans conditions comparables. Les tests synthétiques/JVM et CI ne prouvent pas le passage TUN réel ni les gains Android. Documenter les conditions, anomalies et mesures manquantes. La sécurité totale n'est pas garantie. Les rapports physiques restent des preuves distinctes.
