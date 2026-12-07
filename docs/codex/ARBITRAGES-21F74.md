# Arbitrages groupés du PO — 21f74 (clôture du jalon 1)

Les écarts restants du jalon 1 ne sont plus du code local manquant ; ils dépendent de décisions ou d’infrastructures que seul le PO peut accorder. Chaque point : décision attendue, options, risques, recommandation. Rien n’est engagé sans réponse explicite.

## AR-1 — Modèle de signature des listes (bloque Q38 Q39 Q41 Q43 Q45 A13, bloc A)
Contrainte actuelle : chaque paire signée expire au plus tard 7 jours après signature ; clés hors ligne ; aucun téléphone ne signe. Sans opérateur qui re-signe chaque semaine, les deux protections expirent.
- **(a) Signature manuelle hors ligne hebdomadaire** par le PO. Aucun code. Risque élevé d’oubli → expiration, état dégradé chez tous les utilisateurs.
- **(b) Signature automatique dans une CI isolée** (clé dans un secret de dépôt dédié). Simple, mais clé en ligne : une compromission permet de diffuser une liste malveillante jusqu’à rotation par mise à jour d’APK.
- **(c) Racine hors ligne + clé de délégation en ligne à durée limitée** (modèle de type TUF). L’APK n’embarque que les racines publiques ; la racine, hors ligne, certifie une clé de signature quotidienne valable ≤90 jours ; une CI isolée signe chaque jour avec la clé déléguée. Compromission bornée dans le temps et révocable sans mise à jour d’APK. Nécessite un chantier client (format de délégation, plancher, tests) et une procédure trimestrielle du PO.
- **Recommandation : (c)**, (b) en transition seulement si le calendrier l’impose.

## AR-2 — Sources et licences (Q10 Q15 Q18 A13)
Vérifié le 7/12/2026 : l’en-tête AdAway indique CC BY 3.0 ; HaGeZi est distribué sous GPL-3.0 ; la liste d’avertissement de CERT Polska est publique et gratuite, sans licence explicite trouvée, et vise principalement des fraudes ciblant la Pologne.
- Publicité : approuver AdAway (attribution obligatoire dans « À propos ») comme base, HaGeZi Light seulement après résolution des 8 alertes PSL et acceptation de la notice GPL-3.0.
- Cyber : CERT Polska nécessite une confirmation écrite des conditions de réutilisation (démarche du PO) et reste peu représentative des menaces françaises. Une source à forte pertinence française reste à identifier ; à défaut, la cyberprotection repose sur le résolveur protecteur H4 (AR-5) et la liste signée garde un rôle complémentaire.
- **Décision attendue** : approbation AdAway + attribution ; démarche de licence CERT ; acceptation ou non de données GPL-3.0.

## AR-3 — Hébergement statique (Q45)
Orientation validée : Cloudflare Pages candidat. Manque : création du projet par le PO, domaine ou sous-domaine, autorisation explicite de déposer les quatre fichiers de distribution, revue des journaux d’accès et des coûts de l’offre gratuite. Sans cela, aucune preuve de renouvellement réel n’est possible.

## AR-4 — Rapports de panne (Q78 A06 A07, bloc C)
- **4a Destinataire et conservation** : (i) Cloudflare Worker et stockage avec purge programmée à 29 jours, cohérent avec AR-3, garanties de journalisation et de sauvegarde à vérifier contractuellement ; (ii) petit serveur avec le collecteur Python/SQLite 21f63–64, coût mensuel de l’ordre de quelques euros à confirmer, administration à la charge du PO ; (iii) **report formel** des rapports après la V1, ce qui exige une décision écrite (Q78/A06/A07 marqués « reportés par décision PO », non satisfaits). Recommandation : (i) si AR-3 est accepté, sinon (iii) plutôt qu’un serveur non maintenu.
- **4b Consentement durable** (implémenté et testé en 21f74, inactif) : valider qu’un consentement explicite, lié à l’empreinte schéma + destinataire + conservation, persiste entre redémarrages et mises à jour, avec effacement automatique à tout changement de portée. Remplace la reconfirmation à chaque processus (incompatible avec « automatique »). Recommandation : accepter.
- **4c Android 8–10** : aucune source système fiable. Options : limitation documentée (option absente sur API 26–29) ou gestionnaire d’exception minimal (risque d’écriture sur un fil en panne, contraire au contrat). Recommandation : limitation documentée.

## AR-5 — Résolveur protecteur de secours (H4, Q47)
Cloudflare antimalware candidat principal (12/12 en deux campagnes). DNS4EU écarté de la configuration candidate. Options en cas d’indisponibilité : (a) Quad9 à requalifier ; (b) repli sur résolveur standard avec état « cyberprotection réseau réduite » affiché, la liste locale signée restant active ; (c) aucun repli (risque de coupure d’Internet). Recommandation : (b), conforme à « pas de repli silencieux ».

## AR-6 — Infrastructure de compilation (jalon 2)
Cet environnement ne peut pas joindre le SDK Android ni Google Maven : aucune compilation Android, Lint, NDK quatre ABI ni APK de recette n’est possible ici. Options : (a) **autoriser le push d’une branche isolée** `codex/experimental-21f74` (aucune fusion, publication verrouillée `if: false`, aucun secret de production) pour exécuter la CI sur le SHA exact ; (b) compilation locale par le PO avec `scripts/build-windows.ps1` et retour des journaux. Recommandation : (a).

## AR-7 — Libellés validés contenant du jargon (Q60, Q67) — ajouté en 21f75
Libellés figés par les gardes 21f54 : « Filtrage DNS actif » (accueil), « VPN actif — consultez les filtres dans Pépouz’ » (notification permanente), détails d'état dégradé citant UDP, TCP et « DNS virtuel ». Proposition : « Filtrage actif » ; « Filtrage actif. Touchez pour ouvrir Pépouz’. » ; « Une partie des demandes n'est pas filtrée. Mettez le filtrage en pause, puis réactivez-le. » (les détails techniques restent dans Activité et diagnostics). Ne jamais écrire « Vous êtes protégé » hors des deux protections effectives. **Décision attendue** : accepter ou conserver. Recommandation : accepter.
