# Gestes réservés au PO pour clore le jalon 1 — 21f77

Tout le reste est réalisé ou réalisable par le développement. Ces gestes touchent vos comptes, vos clés ou le dépôt distant : la délégation d'arbitrage ne m'autorise pas à les faire. Aucune clé privée ne doit m'être transmise.

## G1 — Autoriser le push isolé (AR-6) — 1 phrase
Écrire : « J'autorise le push de la branche `codex/experimental-21f77` sur aurelien8485838/Pepouze, sans fusion ni publication ». Effet : CI sur le SHA exact (compilation Android 4 ABI, Lint, cargo-audit, APK de recette isolé). Les publications restent verrouillées (`if: ${{ false }}`).

## G2 — Clés racines hors ligne (AR-1) — ≈ 15 min, poste de confiance hors ligne
```sh
for f in security advertising; do
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out root-$f.pem
  openssl pkey -in root-$f.pem -pubout -out root-$f.pub.pem
  openssl pkey -pubin -in root-$f.pub.pem -outform DER | sha256sum   # empreinte à me communiquer
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out online-$f.pem
  openssl pkey -in online-$f.pem -pubout -out online-$f.pub.pem
  python3 scripts/delegate-signing-key.py --family $f --root-key root-$f.pem \
    --delegated-public online-$f.pub.pem --serial 1 --not-before-ms $(($(date +%s)*1000)) --days 90 --output delegation-$f.txt
done
```
Me transmettre **uniquement** : `root-*.pub.pem`, leurs empreintes, `delegation-*.txt`. Conserver `root-*.pem` hors ligne (deux supports). `online-*.pem` va dans les secrets du dépôt de listes (G3), jamais ailleurs. Renouveler la délégation avant 90 jours (série +1).

## G3 — Dépôt de listes et Pages (AR-3) — ≈ 10 min
Créer le dépôt public `pepouz-listes`, activer GitHub Pages (branche `gh-pages`, HTTPS imposé), ajouter les secrets `ONLINE_SECURITY_KEY` et `ONLINE_ADVERTISING_KEY` (contenu de `online-*.pem`), puis m'autoriser à y pousser le workflow de production des listes (que je fournirai), ou le pousser vous-même.

## G4 — Récepteur des rapports (AR-4) — ≈ 15 min
Créer un compte Cloudflare (offre gratuite, vérifier ses conditions de journalisation), un espace KV `pepouz-crash`, déployer `infrastructure/crash-worker` (`wrangler deploy` avec `wrangler.toml` complété), sur un sous-domaine dédié ; désactiver toute journalisation persistante. Me communiquer l'URL `https://…/v1/crash`. Mettre à jour la politique de confidentialité (destinataire, champs, 29 jours).

## G5 — Licences (AR-2) — courriel
Demander à CERT Polska (cert@cert.pl) l'autorisation écrite de redistribuer la liste d'avertissement dans une application gratuite. Facultatif : la configuration retenue n'en dépend pas.

## Après ces gestes (développement)
Intégration des ancres et de la délégation dans `SignedFeedBootstrap`, workflow de listes, URL du récepteur et écran de consentement avancé, puis preuves : probe des quatre routes, renouvellement réel, réception 204 et expiration observée. Le jalon 1 est clos sur ces preuves.
