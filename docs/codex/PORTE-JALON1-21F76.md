# Porte de clôture du jalon 1 — état au 7 décembre 2026 (21f76)

Matrice : **P71 / M25 / E9 / V7** (112). Les V relèvent de la recette physique (J3) et ne bloquent pas J1. Le jalon 1 se clôt quand plus aucun **E** ne subsiste et que chaque **M** restant est soit levé, soit explicitement rattaché à une mesure physique J3 sans défaut de conception. **Ce n'est pas le cas aujourd'hui** : tous les écarts restants dépendent d'une décision ou d'une infrastructure du PO. Le code local réalisable sans ces décisions est épuisé à ce stade.

## Ce que chaque décision débloque
| Décision | Exigences débloquées | Travail que je réalise dès la réponse |
|---|---|---|
| **AR-1** modèle de signature (rec. c : racine hors ligne + clé déléguée) | E : Q39 Q41 A13 ; M : Q14 Q16 Q37 Q38 Q43 Q52 | Format de délégation, vérification client, plancher/révocation, tests, procédure PO |
| **AR-2** sources/licences | E : Q10 Q18 ; M : Q08 Q09 Q15 Q17 Q49 | Conversion, qualification PSL/faux positifs, attributions « À propos » |
| **AR-3** hébergement (Cloudflare Pages) | E : Q45 ; M : A15 (part) | Procédure de dépôt, probe des quatre routes, preuve de renouvellement |
| AR-1+AR-2+AR-3 réunis | M : Q30 (deux protections par défaut effectives) | Activation `SignedFeedBootstrap.APPROVED`, tests d'activation |
| **AR-4** rapports de panne | E : Q78 A06 A07 ; M : Q76 | Transport/portée qualifiés, écran avancé de consentement, raccordement inactif→actif, preuve de rétention ; ou report formel |
| **AR-5** repli du résolveur | M : Q47 | Repli explicite « protection réduite », tests |
| **AR-6** branche isolée pour la CI | M : Q53 ; prérequis J2 (Q92) | Compilation Android 4 ABI, Lint, cargo-audit, APK de recette isolé |
| **AR-7** libellés validés | M : Q60 Q67 | Réécriture et gardes |

## M restants rattachés à la recette physique (non bloquants pour J1 si aucune décision ne manque)
Q02 Q68 (néophytes, TalkBack, agrandissement), Q07 (compatibilité réelle des applications), Q35 (arrêts forcés constructeurs), Q50 (coût des autocontrôles), A05 (perte récente du compteur après arrêt brutal), Q91 (canal officiel : AR-6 puis J4).

## Ordre recommandé des réponses
1. AR-6 (débloque la vérification de compilation de tout le travail livré depuis 21f74).
2. AR-1, AR-2, AR-3 ensemble (bloc A, la majorité des écarts).
3. AR-4 (bloc C).
4. AR-5, AR-7 (rapides).
