# Contre-audit individuel des 37 exigences M — 21f75

Méthode : relecture du code et des gardes de chaque exigence, corrections locales immédiates quand l'écart est dans le code, promotion en **P** seulement si l'exigence est entièrement présente dans les sources avec une preuve vérifiable (P ≠ preuve physique ; la recette J3 reste due). Aucun écart de conception n'est déplacé vers la recette. Classes : **P** promu ; **M-AR** bloqué par un arbitrage (ARBITRAGES-21F74.md) ; **M-L** écart local restant ; **M-R** code présent mais le critère lui-même exige une mesure ou un comportement constructeur non démontrable hors appareil.

## Promotions (6) — M → P
| Id | Preuve source 21f75 | Recette due |
|---|---|---|
| Q36 | **Corrigé** : `BatteryHelp` + `MainActivity.updateBatteryHelp()` — aide affichée seulement si Android 9+ signale une restriction d'arrière-plan réelle (`isBackgroundRestricted`, sans permission) et si la protection est demandée ; lu à chaque reprise, jamais dans le rendu ; ouverture des réglages de l'application ; aucune demande d'exemption batterie. 88 combinaisons testées, garde UI, 4/4 mutations tuées. Les tueurs propres aux constructeurs ne sont pas détectables et ne sont jamais devinés. | J3 : appareil en mode « Restreint ». |
| Q74 | **Corrigé** : le canal « updates » était créé en importance par défaut sans `setSound(null)`, donc sonore. Nouveaux canaux explicitement sans son, vibration ni lumière ; ancien canal supprimé (seule migration possible, Android fige le son d'un canal) ; notification de mise à jour sur le canal silencieux. Tests sur doubles + garde UI, 6 mutations tuées. | J3 : mise à jour depuis 21f73 sur appareil. |
| Q56 | Bouton unique contextuel `toggle` : Pause / Reprendre / Réessayer / Activer (`MainActivity` l. ~498), recopié sur l'onglet Protection ; pause 5 min et arrêt durable confirmé en avancé (J1.07, 88 assertions). Le bouton d'installation n'apparaît que si une mise à jour vérifiée existe (Q91). | J3. |
| Q55 | Accueil : logo officiel, carte d'état unique, état cyber/publicité, compteur cumulé local (J1.09), une action ; éléments interdits vérifiés par `test-ui-policy.py` ; branding 29 ressources verrouillées. L'aide batterie (Q36) n'apparaît que sur restriction réelle. | J3 : revue visuelle et néophytes. |
| Q69 | Orientation portrait demandée pour les deux activités du manifeste, aucune interception `configChanges`, toutes les pages en `ScrollView` (secours si Android impose une autre orientation). | J3 : rotation imposée, grands écrans. |
| A03 | Même preuve que Q69. | J3. |

## Corrigé mais maintenu M
| Id | Constat et correction | Reste |
|---|---|---|
| Q60 | **Corrigé** : un échec de démarrage affichait le nom de l'exception Java (`Erreur VPN : IllegalStateException`) et des textes techniques libres (« Tunnel interrompu ») étaient enregistrés. Vocabulaire fermé `ProtectionError` (6 codes, valeurs des versions antérieures converties prudemment, noms d'exception jamais réaffichés) et 6 messages courts avec action. 8 mutations tuées. | Les détails d'état dégradé validés en 21f54 contiennent « UDP/TCP » et « DNS virtuel » : formulation soumise à AR-7. |

## Maintenus M — bloqués par arbitrage (M-AR)
| Id | Raison | Arbitrage |
|---|---|---|
| Q08, Q15, Q49 | Couverture et faux positifs dépendent de sources admises | AR-2 |
| Q09, Q17 | Qualification des sources et règles conservatrices sur corpus réels | AR-2 |
| Q14, Q16 | Aucune source cyber de production active | AR-1, AR-2 |
| Q30 | Deux protections par défaut effectives impossibles sans listes signées actives | AR-1, AR-2, AR-3 |
| Q37, Q43 | Expiration et renouvellement réel des listes signées | AR-1, AR-3 |
| Q38 | Détection de changement assurée par le manifeste signé (21f49) ; aucune source active | AR-1, AR-3 |
| Q47 | Comportement de repli du résolveur protecteur | AR-5 |
| Q52 | Révocation/récupération par confiance indépendante : dépend du modèle de clés | AR-1 |
| Q76 | Exception consentie des rapports | AR-4 |
| Q91 | Canal officiel, signature de diffusion | AR-6 puis J4 |
| A15 | Coût de l'infrastructure (hébergement, rapports) | AR-3, AR-4 |

## Maintenus M — écart local restant (M-L), prochains chantiers
| Id | Écart | Critère de clôture |
|---|---|---|
| Q67 | Libellés validés « Filtrage DNS actif », notification « VPN actif — consultez les filtres », détails UDP/TCP figés par les gardes | Décision AR-7 puis réécriture et gardes |
| Q28 | Conflit avec un autre VPN : révocation gérée, explication courte à confirmer sur tous les chemins (révocation, démarrage refusé, verrouillage) | Revue de chaque chemin + test |
| Q32 | Recommandation VPN permanent présente dans les limites ; parcours initial à simplifier | Parcours initial court testé |
| Q72, Q19, Q73 | Politique d'alerte : seuils d'interruption persistante, incidents cyber signalés seulement si action utile | Politique écrite, seuils, tests hôte |
| Q26 | Contournements (DNS chiffré des applications) : limites documentées, détection partielle | Inventaire et atténuations compatibles sans interception |
| Q53 | A-008 Maven, A-014 licences | Jalon 2 (CI, AR-6) |
| Q68, Q02 | Gardes statiques TalkBack/contraste/agrandissement présentes ; preuve d'usage absente | Recette TalkBack et néophytes J3 |

## Maintenus M — mesure ou comportement d'appareil intrinsèque (M-R)
| Id | Code présent | Pourquoi pas P |
|---|---|---|
| Q07 | Routes DNS seules, exclusions, compatibilité | Le critère est la compatibilité réelle des applications |
| Q35 | START_STICKY, BootReceiver, TunnelRecovery, aide batterie | Arrêts forcés et tueurs constructeurs non couverts par une aide ciblée |
| Q50 | Watchdog, TcpHealth, autotests | Couverture et coût à mesurer |
| A05 | Compteur persistant par lots | Perte récente après arrêt brutal à qualifier |

Résultat : P65 / M31 / E9 / V7 (112). Aucune exigence E ou V modifiée.
