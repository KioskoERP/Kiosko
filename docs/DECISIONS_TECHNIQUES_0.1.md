# Décisions techniques — Socle commun Kiosko — Prompt 0.1

**Version :** 1.0  
**Date :** 1 novembre 2026  
**Source :** `Prompt/Prompts_00_Socle_commun.pdf` et sa version texte `Prompts_00_Socle_commun.txt`.  
**Distribution retenue :** APK privés distribués directement aux clients, hors boutique d'applications publique.

## Décision 1 — Pile mobile unique

**Choix : Android natif Kotlin, Jetpack Compose, Room et WorkManager.**

Comparaison demandée, centrée sur la réception de SMS en arrière-plan et les téléphones d'entrée de gamme :

1. Kotlin natif utilise directement `Telephony.Sms.Intents.SMS_RECEIVED_ACTION` et le récepteur Android, sans pont de plugin.
2. Le récepteur traite l'événement immédiatement et de façon courte; il confie le travail durable à WorkManager.
3. Room fournit une base locale transactionnelle; les écrans et règles métier peuvent fonctionner sans réseau.
4. AndroidX, Kotlin et Compose sont gratuits et leurs composants sont disponibles sous licences libres adaptées à une application commerciale.
5. Sur les appareils modestes, le code natif évite le coût d'un moteur d'interface supplémentaire et limite les couches d'exécution.
6. Flutter peut fournir une excellente interface, mais la réception SMS et le travail persistant exigent toujours des plugins natifs Android.
7. Capacitor repose sur une WebView; l'accès SMS et les tâches de fond passent également par des plugins natifs.
8. Dans Flutter comme dans Capacitor, les cas critiques dépendent de la qualité, de la maintenance et de la compatibilité du plugin avec la version Android du téléphone.
9. Kotlin permet de contrôler directement les permissions, le cycle de vie du récepteur, la base locale et la reprise des travaux.
10. **Conclusion : Kotlin natif est retenu**, car le chemin critique SMS et le stockage hors ligne sont des fonctions Android centrales; les sept applications peuvent partager les mêmes composants et services Kotlin.

Le récepteur déclarera la permission Android `RECEIVE_SMS`. Il ne sera ajouté qu'aux produits qui exploitent effectivement les SMS. Le traitement des PIN/OTP suit la règle de sécurité du projet : aucun PIN/OTP n'est lu, conservé, transmis ou affiché; un message qui en contient est ignoré. Cette règle est une exigence fonctionnelle et de confidentialité du projet.

## Décision 2 — Organisation du dépôt

**Choix : monorepo unique, avec un noyau partagé et sept applications autonomes.**

| Option | Avantages | Limites |
|---|---|---|
| Monorepo | Une seule passation; partage des fonctions communes; cohérence des versions; corrections transversales; tests communs; évolution coordonnée du backend et des clients. | Dépôt plus volumineux; discipline de modularité nécessaire; une modification du noyau demande des tests de non-régression sur les sept applications. |
| Dépôts séparés | Cycle de publication indépendant; séparation forte des équipes et droits; historiques plus ciblés. | Duplication des corrections; dérive des versions; synchronisation plus difficile des contrats; sept dépôts à maintenir pour un seul socle fonctionnel. |

### Structure cible

```text
Kiosko/
├── apps/
│   ├── kiosko/
│   ├── bootik/
│   ├── zipple/
│   ├── naxa-services/
│   ├── cotiz/
│   ├── loyable/
│   └── naxa-hotel/
├── core/
│   └── shared/
├── supabase/
├── docs/
└── gradle/
```

Chaque module `apps/*` génère son propre APK, son identifiant Android, ses ressources de marque et sa version. Les applications dépendent de `:core:shared`; elles ne dépendent pas les unes des autres. Le noyau partagé accueille les contrats communs, les services Android réutilisables, les composants d'interface et les règles transversales.

### Saveurs de build proposées

- Dimension `environment` : `dev`, `staging`, `prod`.
- Types : `debug` et `release`.
- Les variantes `release` sont signées pour la distribution privée par APK.
- Chaque application garde son propre `applicationId`, son `versionCode` et son `versionName`.

**Alignement de la structure actuelle :** le dépôt déclare déjà sept modules applicatifs et un module partagé. Kiosko se trouve actuellement dans `:app`; les six autres applications sont dans `:apps:*`. La structure cible uniformise Kiosko sous `:apps:kiosko`.

## Décision 3 — Identifiants d'installation

Les identifiants actuellement présents dans les fichiers Gradle sont retenus comme identifiants Android officiels des sept produits :

| Application | Code métier | `applicationId` retenu |
|---|---|---|
| Kiosko | `kiosko` | `com.naxa.kiosko` |
| Bootik | `bootik` | `com.naxa.bootik` |
| Zipple | `zipple` | `com.naxa.zipple` |
| NAXA Services | `naxa_services` | `com.naxa.services` |
| CotiZ | `cotiz` | `com.naxa.cotiz` |
| Loyable | `loyable` | `com.naxa.loyable` |
| NAXA Hotel | `naxa_hotel` | `com.naxa.hotel` |

Les codes métier sont déjà présents dans `core/shared/ProductApp.kt`. Les identifiants Android sont conservés de façon permanente afin de préserver la continuité d'installation et de mise à jour des APK.

## Décision 4 — Conventions de développement

### Nommage et modularité

- Packages Kotlin : minuscules, préfixe `com.naxa`.
- Classes, objets, types et composables : `PascalCase`.
- Fonctions, propriétés et variables : `camelCase`.
- Constantes : `UPPER_SNAKE_CASE`.
- Modules : `:core:shared` et `:apps:<produit>`.
- Tables et colonnes PostgreSQL : `snake_case`.
- Les contrats partagés sont explicites; aucune application spécialisée ne lit les détails internes d'une autre.

### Internationalisation français / English

- Toutes les chaînes utilisateur sont externalisées : `res/values/strings.xml` et `res/values-en/strings.xml`.
- Aucun libellé métier n'est écrit en dur dans les écrans ou les composants.
- Les clés sont stables et nommées par fonction, par exemple `payment.confirm`, et ne reprennent pas le texte traduit.
- Français par défaut; anglais intégralement disponible.
- Les dates, nombres et montants respectent la locale. Les calculs monétaires utilisent des entiers en francs CFA, sans flottants, et l'affichage suit le format `45 000 F`.

### Thème visuel par application

Un système commun de jetons sémantiques définit couleurs, typographies, espacements, formes, bordures et états. Chaque application injecte les valeurs dérivées de son propre logo. Les composants partagés consomment les jetons, pas des couleurs codées dans les écrans. Un état est toujours indiqué par une icône et un libellé. Le contraste du texte est d'au moins 4,5:1.

### Gestion des erreurs

Les erreurs sont normalisées avec un code stable et une catégorie : validation, permission, réseau, authentification, stockage, conflit de synchronisation ou erreur inattendue. L'interface affiche un message localisé, décrit l'action corrective possible et distingue une erreur définitive d'une opération pouvant être reprise.

### Journaux

Les journaux sont structurés : horodatage UTC, niveau, application, module, code d'événement et identifiant de corrélation. Ils excluent les PIN, OTP, mots de passe, jetons, SMS bruts et données personnelles non nécessaires. Les journaux de diagnostic ne remplacent jamais les données métier.

### Versionnement et table `app_versions`

- Format utilisateur : `MAJOR.MINOR.PATCH` dans `versionName`.
- `versionCode` entier strictement croissant pour chaque application.
- Version minimale supportée et version recommandée gérées par application.
- Champs proposés : `id`, `app_code`, `version_code`, `version_name`, `min_supported_version_code`, `min_android_sdk`, `target_sdk`, `release_channel`, `is_mandatory`, `release_notes`, `released_at`, `created_at`.
- Contrainte d'unicité : `(app_code, version_code)`.
- Date en UTC; `app_code` contrôlé contre les sept codes métier.
- Les versions des plugins et dépendances sont centralisées dans `gradle/libs.versions.toml`.

## Décision 5 — Bibliothèques gratuites retenues

| Fonction | Bibliothèque/API retenue | Licence | Usage |
|---|---|---|---|
| Scan code-barres et QR | CameraX + ZXing Core | Apache-2.0 pour les bibliothèques citées | Capture native, décodage local des formats courants. Le cœur ZXing est isolé derrière une interface pour permettre un remplacement sans toucher aux écrans. |
| OCR de photos | Tesseract 5 + modèles `tessdata_fast` français et anglais | Apache-2.0 pour le moteur et les données `tessdata` | Reconnaissance locale, sans transfert de photo à un service externe. Les modèles sont chargés à la demande. |
| Reconnaissance vocale | Vosk Android + `vosk-model-small-fr-0.22` et `vosk-model-small-en-us-0.15` | Apache-2.0 pour l'API et ces modèles | Dictée hors connexion. Les petits modèles font environ 41 Mo pour le français et 40 Mo pour l'anglais; empreinte mémoire d'environ 300 Mo à prendre en compte sur les appareils modestes. |
| Lecture et création PDF | Android `PdfRenderer` et `PdfDocument` | API native Android | Lecture et génération de reçus et documents, sans dépendance PDF tierce. |
| Graphiques | Vico Compose 3.3.1 stable | Apache-2.0 | Graphiques Compose; la version stable 3.3.1 est retenue plutôt qu'une préversion 3.4.0. |

Dépendances structurantes retenues : Jetpack Compose/Material 3, Room, WorkManager, CameraX et AndroidX. Leur licence est Apache-2.0. Avant distribution, un inventaire des licences des dépendances transitives et les notices correspondantes seront inclus dans le dossier de livraison. Les licences des modèles OCR et vocaux sont contrôlées séparément de celles des moteurs.

## Décision 6 — Matrice de versions de référence

| Composant | Version retenue |
|---|---|
| JDK de compilation | 17 |
| Gradle Wrapper | 9.6.0 |
| Android Gradle Plugin | 9.5.0 |
| Kotlin | 2.4.21 |
| Compose Compiler plugin | `org.jetbrains.kotlin.plugin.compose`, même version que Kotlin |
| `compileSdk` | 36 |
| `targetSdk` | 36 |
| `minSdk` | 26 |

Cette matrice correspond aux versions stables publiées et aux exigences de compatibilité AGP 9.5.0 (Gradle 9.6.0 et JDK 17). Le SDK minimum 26 est conservé pour maintenir la compatibilité visée avec les téléphones ciblés. Les versions actuelles constatées dans le dépôt restent AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35 et min SDK 26; leur alignement sur la matrice de référence appartient à l'étape d'implémentation Gradle.

## Décision 7 — Distribution privée

- Le produit est distribué sous forme d'APK privés, remis directement aux clients par le canal contrôlé par l'organisation.
- Chaque APK de production est signé avec une clé de signature de production; la clé privée est conservée hors du dépôt et sauvegardée de manière contrôlée.
- Les APK `dev`, `staging` et `prod` utilisent des configurations séparées.
- Les mises à jour sont identifiées par application, versionCode et empreinte de signature; l'appareil refuse une mise à jour dont la signature ne correspond pas à celle de l'application installée.
- Les procédures de génération, signature, vérification et remise des APK sont documentées dans le dossier de livraison.

## Règles transversales du socle

- Android uniquement et fonctionnement hors connexion d'abord.
- Aucun PIN/OTP lu, conservé, transmis ou affiché; un SMS qui en contient est ignoré.
- Aucun message WhatsApp ne contient de PIN/OTP; aucun SMS brut ni numéro personnel n'est envoyé à un service externe.
- L'IA propose et explique; un humain confirme les paiements et toute modification de solde.
- Les comptes clients sont créés par l'administration; aucun libre-enregistrement.
- Un seul backend Supabase partagé par les sept applications avec isolation stricte.
- Les parcours sont conçus pour des non-techniciens et téléphones modestes : grands boutons, écrans simples, trois actions maximum vers un écran clé, application légère.

## Questions et décisions par défaut

Aucune réponse n'est nécessaire pour clôturer le cadrage 0.1. Les choix par défaut sont :
1. Distribution : APK privé direct — **décision prise par le porteur**.
2. Identifiants Android : conserver exactement les sept identifiants existants — retenu.
3. `minSdk` : conserver 26 — retenu pour la compatibilité visée; une hausse nécessitera une décision explicite.

## Références techniques vérifiées le 1 novembre 2026

- Android SMS broadcast et permission `RECEIVE_SMS` : https://developer.android.com/reference/android/provider/Telephony.Sms.Intents
- Android WorkManager : https://developer.android.com/develop/background-work/background-tasks/persistent
- AGP 9.5.0, compatibilité Gradle/JDK : https://developer.android.com/build/releases/agp-9-5-0-release-notes
- Kotlin 2.4.21 : https://kotlinlang.org/docs/releases.html
- ZXing et licence Apache-2.0 : https://github.com/zxing/zxing
- Tesseract et licence Apache-2.0 : https://github.com/tesseract-ocr/tesseract
- Données OCR Tesseract : https://github.com/tesseract-ocr/tessdata_fast
- Vosk et licences des modèles : https://alphacephei.com/vosk/models
- Vico et versions stables : https://github.com/patrykandpatrick/vico/releases
- PDF Android : https://developer.android.com/reference/android/graphics/pdf/PdfDocument et https://developer.android.com/reference/android/graphics/pdf/PdfRenderer

## Verdict

**PROMPT 0.1 — TERMINÉ.** Le choix de pile, l'architecture du monorepo, les saveurs, les conventions, les sept identifiants, les bibliothèques/licences, les versions de référence et la distribution privée sont décidés et documentés. Le livrable est le présent document de décisions.
