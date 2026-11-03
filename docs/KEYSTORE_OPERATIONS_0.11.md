# Opérations de signature privée — Prompt 0.11

1. Un responsable génère le keystore sur une machine maîtrisée avec Android `keytool` et une clé RSA/ECDSA conforme aux exigences Android de l'organisation. Le fichier n'est jamais placé dans le dépôt, dans les pièces jointes ou dans un dossier synchronisé publiquement.
2. Conserver au moins deux sauvegardes chiffrées hors ligne, dans deux emplacements physiques différents. Enregistrer séparément les mots de passe dans un gestionnaire de secrets. Tester régulièrement une restauration sur une machine isolée.
3. Définir `KIOSKO_KEYSTORE_FILE`, `KIOSKO_KEY_ALIAS`, `KIOSKO_KEYSTORE_PASSWORD` et `KIOSKO_KEY_PASSWORD` uniquement dans l'environnement local de build. Ne jamais les passer en arguments visibles ou les imprimer dans les logs.
4. `scripts/build-private-apks.sh` build les sept variantes release avec R8. `scripts/fingerprint-apks.sh` calcule SHA-256 des APK et du certificat avec `apksigner`.
5. Enregistrer chaque certificat autorisé dans `public.apk_signing_keys` via un administrateur, et la version/hash/URL dans `public.app_versions` avant d'activer les synchronisations en production.
6. Le client calcule l'empreinte depuis le certificat installé via `PackageManager`; l'Edge Function la compare aux clés autorisées et à la version minimale. Une empreinte inconnue ou une version non enregistrée est refusée.

**Limite de sécurité :** le hash du certificat APK détecte les re-signatures/repackages ordinaires. Ce n'est pas une attestation matérielle : un appareil rooté ou un runtime compromis peut falsifier les informations remontées par l'application. Pour une garantie anti-tamper forte, prévoir ultérieurement Play Integrity ou une attestation équivalente, ce qui est hors du périmètre gratuit garanti ici.


## Limite d'intégration Android du lot actuel

`KioskoOfflineBootstrap.install(...)` sait injecter `AndroidBuildAttestation` dans le worker, mais les sept applications n'ont pas encore de `Application`/fournisseur de session Auth configuré pour appeler ce bootstrap. Le contrôle serveur et le transport sont donc préparés et testés au niveau contrat, mais l'envoi du hash depuis un APK réel n'est pas encore certifié. Ne pas considérer la protection de synchronisation comme activée en production tant que l'authentification applicative et le bootstrap n'ont pas été raccordés puis testés sur appareil.
