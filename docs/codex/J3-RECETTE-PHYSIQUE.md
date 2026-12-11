# Recette physique locale (expérimentale)

Base CI247, commit 6258d824. Artefact : https://github.com/aurelien8485838/Pepouze/actions/runs/48801902248/artifacts/16529589552

Prérequis : Python 3, OpenSSL, ADB et aapt (Android SDK Build Tools) dans PATH, référence PSL dont SHA256 a été vérifié séparément, smartphone de test autorisé en USB. Ne pas utiliser un appareil dont la connectivité est critique. Extraire l'APK et comparer son SHA256 au fichier CI. Ne pas remplacer une installation existante : désinstaller manuellement uniquement le paquet expérimental si nécessaire (ses données seront perdues).

```powershell
py -3 scripts/install-j3-device-recipe.py --apk "C:\Test\Pepouze-test.apk" --apk-sha256 <SHA256_CI> --psl "C:\Test\public_suffix_list.dat" --psl-sha256 <SHA256_PSL> --output "C:\Test\installation.json" --consent-install-and-network
```

Le corpus est acquis directement depuis AdAway ; clé temporaire détruite, signature valable sept jours, transfert exact dans les fichiers privés du paquet expérimental. Aucune publication, aucune clé officielle, aucun consentement VPN automatisé. Le rapport INSTALLED_NOT_QUALIFIED ne prouve pas l'efficacité. En cas d'échec après installation, le paquet expérimental peut rester installé ; ne pas effacer d'autres applications.

Démarrage explicite : `adb shell am start -n fr.bloquepub.app.experimental/fr.bloquepub.app.VpnRecipeActivity`. Accepter manuellement la boîte de consentement Android. Arrêt : `adb shell am start -a stop -n fr.bloquepub.app.experimental/fr.bloquepub.app.VpnRecipeActivity`. Collecte : script collect-j3-device.py avec le même SHA256. La recette complète nécessite encore des sondes indépendantes et mesures physiques. Aucune admission opérationnelle.
