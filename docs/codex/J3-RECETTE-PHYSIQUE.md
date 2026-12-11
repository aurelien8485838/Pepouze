# Recette physique locale (expérimentale)

Base CI247, commit 6258d824. Artefact : https://github.com/aurelien8485838/Pepouze/actions/runs/48801902248/artifacts/16529589552

Prérequis : Python 3, OpenSSL, ADB et aapt (Android SDK Build Tools) dans PATH, référence PSL dont SHA256 a été vérifié séparément, smartphone de test autorisé en USB. Ne pas utiliser un appareil dont la connectivité est critique. Extraire l'APK et comparer son SHA256 au fichier CI. Ne pas remplacer une installation existante : désinstaller manuellement uniquement le paquet expérimental si nécessaire (ses données seront perdues).

```powershell
py -3 scripts/install-j3-device-recipe.py --apk "C:\Test\Pepouze-test.apk" --apk-sha256 <SHA256_CI> --psl "C:\Test\public_suffix_list.dat" --psl-sha256 <SHA256_PSL> --output "C:\Test\installation.json" --consent-install-and-network
```

Le corpus est acquis directement depuis AdAway ; clé temporaire détruite, signature valable sept jours, transfert exact dans les fichiers privés du paquet expérimental. Aucune publication, aucune clé officielle, aucun consentement VPN automatisé. Le rapport INSTALLED_NOT_QUALIFIED ne prouve pas l'efficacité. En cas d'échec après installation, le paquet expérimental peut rester installé ; ne pas effacer d'autres applications.

Démarrage explicite : `adb shell am start -n fr.bloquepub.app.experimental/fr.bloquepub.app.VpnRecipeActivity`. Accepter manuellement la boîte de consentement Android. Arrêt : `adb shell am start -a stop -n fr.bloquepub.app.experimental/fr.bloquepub.app.VpnRecipeActivity`. Collecte : script collect-j3-device.py avec le même SHA256. La recette complète nécessite encore des sondes indépendantes et mesures physiques. Aucune admission opérationnelle.

## Parcours unifié Windows/Linux

Utiliser les deux APK issus de la même CI, à partir de CI253 (https://github.com/aurelien8485838/Pepouze/actions/runs/48844697410). Vérifier l'archive et le SHA256 de l'APK principal auprès des preuves CI ; calculer le SHA256 de l'APK de sondes extrait de l'archive authentifiée. Ne pas confondre empreinte mesurée et approbation indépendante.

```powershell
py -3 scripts/run-j3-physical-recipe.py --apk C:\Test\Pepouze-test.apk --apk-sha256 SHA256_APK --probe-apk C:\Test\app-debug-androidTest.apk --probe-sha256 SHA256_PROBE --psl C:\Test\public_suffix_list.dat --psl-sha256 SHA256_PSL --output C:\Test\recette-01 --consent-physical-recipe
```

L'opérateur démarre explicitement le VPN, accepte la boîte Android et confirme READY. Le script ne désinstalle rien et n'efface pas logcat. Trois rapports et un index SHA256 sont produits, y compris un index INCOMPLETE si une étape échoue. Arrêter manuellement le VPN après l'essai. Les sondes fixes et observations ne valent pas qualification représentative ni admission de production.

## Intégrité des deux APK de recette

L'archive CI `Pepouze-test-experimental-dns` contient les deux APK, leurs empreintes SHA256 séparées et le commit de construction. Le fichier `Pepouze-probe.apk.sha256` référence `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Comparer les deux empreintes après extraction (`Get-FileHash -Algorithm SHA256` sous PowerShell), et vérifier le commit dans `Pepouze-recipe-commit.txt` contre la CI sélectionnée. Ne sélectionner qu'une CI intégralement réussie. Ces APK expérimentaux ne sont ni une distribution officielle ni une preuve de qualification physique.
