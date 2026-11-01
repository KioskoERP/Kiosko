# Décisions techniques — Prompt commun 0.1

Date : 2026-11-01  
Source normative : `Prompt/Prompts_00_Socle_commun.pdf` dans le dépôt et copie texte `Prompts_00_Socle_commun.txt` de l'archive fournie.  
Périmètre : exclusivement le prompt 0.1. Ce document définit la pile, l'architecture et les conventions. Il ne crée aucun code, aucune migration et aucune configuration exécutable.

## 1. Choix de pile : Android natif Kotlin

**Décision : Kotlin natif, AndroidX et Jetpack Compose.**

Comparaison :

| Critère | Android natif Kotlin | Flutter | Capacitor |
|---|---|---|---|
| Accès aux SMS | API Android directe : `SMS_RECEIVED_ACTION`, `BroadcastReceiver`, permission `RECEIVE_SMS` | Passe par un plugin qui doit implémenter le même récepteur Android | Passe par un plugin natif et un pont JavaScript |
| Travail persistant | Room et WorkManager intégrés à l'écosystème Android | Plugins/liaisons nécessaires pour Room/SQLite et WorkManager | Plugins natifs et pont JS nécessaires |
| Contrôle Android | Contrôle direct des permissions, services, cycle de vie et stockage | Bon contrôle possible, mais code natif/plugin requis pour les cas sensibles | Dépendance plus forte à la disponibilité et à la maintenance des plugins |
| Interface multi-écrans | Compose natif, cohérent avec Android | Très bon moteur d'interface multiplateforme | Interface Web dans WebView |
| Hors connexion | Room natif; pas de pont entre UI et stockage | Possible, mais nécessite des plugins natifs stables | Possible, mais stockage et tâches de fond dépendent des plugins |
| Limites | Android uniquement; code Kotlin spécialisé | Plugins critiques à auditer et maintenir; une partie SMS reste native | WebView et pont plugin ajoutent complexité et risque de performance sur appareils modestes |

**Pourquoi Kotlin natif :** la contrainte déterminante est la réception et le traitement local d'événements SMS, puis la persistance et la reprise de travaux même après fermeture/redémarrage. Le code natif donne un accès direct aux API Android et évite de faire dépendre cette partie d'un plugin tiers. Flutter et Capacitor peuvent techniquement le faire, mais le chemin critique SMS resterait du code Android natif derrière un pont. Kotlin + Compose permet en outre de partager les composants et la logique entre les sept applications sans imposer une interface WebView.

**Limite importante :** le natif ne garantit pas à lui seul une exécution permanente. Android et certains constructeurs appliquent des restrictions d'arrière-plan et de batterie. Le récepteur doit faire le minimum, enregistrer un événement minimal et déléguer le traitement durable à WorkManager; la réception et la reprise seront validées sur les appareils cibles lors des prompts d'implémentation. Android recommande WorkManager pour les tâches persistantes, mais précise qu'il ne remplace pas les mécanismes d'exécution immédiate.

## 2. Choix d'organisation : monorepo

**Décision : un seul dépôt Git, sept modules d'application indépendants et un socle partagé.**

Structure cible :

```text
Kiosko/
  apps/
    kiosko/
    bootik/
    zipple/
    naxa-services/
    cotiz/
    loyable/
    naxa-hotel/
  core/
    shared/
  supabase/
  docs/
```

- Chaque dossier `apps/*` produit son APK, possède son identifiant d'application, son icône, ses textes et son thème.
- `core/shared` contient les composants communs réellement réutilisables : conventions, services Android partagés, composants UI, localisation et contrats de domaine.
- Les applications ne dépendent jamais les unes des autres; elles dépendent du socle commun.
- Les versions et les changements du socle sont suivis dans le même dépôt; un correctif commun peut être relu pour les sept applications.
- Les variantes Gradle proposées sont `dev` et `prod` dans une dimension d'environnement, avec les types de build `debug` et `release`. Une variante par produit n'est pas nécessaire puisque chaque produit est déjà un module distinct.
- Limites : dépôt plus volumineux et nécessité de maîtriser les dépendances entre modules; les APK et numéros de version restent indépendants.

**Alignement à réaliser lors de l'implémentation autorisée :** le dépôt actuel utilise `:app` pour Kiosko et `:apps:*` pour les six autres. La cible uniforme est `:apps:kiosko` plus les six autres modules. Ce renommage est une modification de configuration/code et n'est donc pas fait dans le prompt 0.1.

## 3. Identifiants, nommage et conventions

### Identifiants stables

Les identifiants métier déjà présents dans `core/shared/ProductApp.kt` sont conservés :

| Produit | Code métier | Identifiant Android proposé (actuel dans Gradle) |
|---|---|---|
| Kiosko | `kiosko` | `com.naxa.kiosko` |
| Bootik | `bootik` | `com.naxa.bootik` |
| Zipple | `zipple` | `com.naxa.zipple` |
| NAXA Services | `naxa_services` | `com.naxa.services` |
| CotiZ | `cotiz` | `com.naxa.cotiz` |
| Loyable | `loyable` | `com.naxa.loyable` |
| NAXA Hotel | `naxa_hotel` | `com.naxa.hotel` |

Ces identifiants Android ne doivent plus changer après publication, car ils identifient chaque application auprès d'Android et des mécanismes de mise à jour.

### Nommage

- Packages Kotlin : minuscules, préfixe `com.naxa`.
- Types, classes et composables : `PascalCase`; fonctions et propriétés : `camelCase`; constantes : `UPPER_SNAKE_CASE`.
- Tables et colonnes PostgreSQL : `snake_case`; identifiants métier d'application : codes stables du tableau ci-dessus.
- Modules Gradle : `:core:shared` et `:apps:<code-produit>`.
- Une application spécialisée ne lit ni ne modifie directement les détails internes d'une autre application. Les échanges passent par contrats partagés explicites.

### Internationalisation FR/EN

- Toute chaîne visible vient des ressources Android : `res/values/strings.xml` pour le français et `res/values-en/strings.xml` pour l'anglais.
- Les écrans Compose utilisent les ressources, jamais des libellés métier écrits directement dans les composables.
- Clés fonctionnelles stables et contextualisées, par exemple `sales.payment.confirm`, sans reprendre le texte traduit comme identifiant.
- Dates, heures, nombres et monnaies sont formatés selon la locale; les montants métier sont calculés en entiers CFA, sans calcul flottant.
- Le français est la langue par défaut; l'anglais est disponible par sélection système/utilisateur. Les traductions sont testées pour les deux langues.

### Thème par produit

- Un système de jetons partagé définit les rôles sémantiques : couleurs de fond/surface, texte, action, danger, succès, bordures, typographie, espaces, formes et états.
- Chaque application fournit ses valeurs de marque dérivées de son logo; aucune couleur ni police n'est inventée dans ce cadrage.
- Un état est toujours présenté par une icône ET un libellé; le contraste texte/fond visé est au moins 4,5:1.
- Les composants communs consomment les rôles sémantiques, jamais des couleurs codées directement dans les écrans.

### Erreurs et journaux

- Les erreurs métier et techniques sont normalisées en catégories stables : validation, permission, réseau, authentification, stockage, conflit de synchronisation et erreur inattendue.
- Chaque erreur conserve un code stable pour le support; l'interface affiche un message localisé, compréhensible et une action corrective quand elle existe.
- Les journaux sont structurés (date, niveau, produit, fonctionnalité, identifiant de corrélation), sans contenu SMS brut, PIN, OTP, jetons, mots de passe ou données personnelles superflues.
- Les erreurs de réseau/hors-ligne ne sont pas présentées comme des échecs définitifs si une reprise est possible.

## 4. Versionnement et table app_versions

- Version utilisateur : `MAJOR.MINOR.PATCH` dans `versionName`.
- `versionCode` entier strictement croissant, géré indépendamment pour chacun des sept identifiants Android.
- La version minimale obligatoire et la version recommandée sont pilotées par le backend via `app_versions`; l'application ne se bloque jamais sur une simple mise à jour facultative.
- Champs proposés pour `app_versions` (le schéma sera écrit au prompt 0.2, pas ici) : `id`, `app_code`, `version_code`, `version_name`, `min_supported_version_code`, `min_android_sdk`, `target_sdk`, `release_channel`, `is_mandatory`, `release_notes`, `released_at`, `created_at`.
- Contraintes attendues : unicité de `(app_code, version_code)), code produit contrôlé, version minimale inférieure ou égale à la version publiée, dates UTC.
- Le catalogue Gradle `gradle/libs.versions.toml` sera le point unique de définition des versions de plugins et dépendances lors de l'étape d'implémentation.

## 5. Bibliothèques gratuites retenues

| Besoin | Choix | Licence / coût | Motif et réserve |
|---|---|---|---|
| Scan code-barres / QR | AndroidX CameraX + ZXing Core | Apache-2.0; gratuit | Caméra native et décodage local multi-formats. ZXing est en mode maintenance : conserver le cœur de décodage isolé pour pouvoir le remplacer sans toucher aux écrans. |
| OCR photo | Tesseract 5 + modèle `fra` et `eng` de `tessdata_fast` | Apache-2.0 pour le moteur et les modèles cités; gratuit | Traitement local, sans envoyer les images à un service externe. Intégration Android via JNI/NDK à mesurer sur téléphones d'entrée de gamme; le poids des modèles impose de ne charger que les langues utiles. |
| Reconnaissance vocale | Vosk Android API + `vosk-model-small-fr-0.22` et `vosk-model-small-en-us-0.15` | Apache-2.0 pour l'API et ces deux modèles; gratuit | Fonctionne hors connexion. Le modèle français compact est d'environ 41 Mo et le modèle anglais environ 40 Mo; test mémoire/CPU obligatoire. Ne pas utiliser le modèle français `pguyot` sous CC-BY-NC-SA pour une application commerciale. |
| Lecture et création PDF | Android SDK `PdfRenderer` et `PdfDocument` | API de la plateforme Android; aucune dépendance tierce à ajouter | Suffisant pour le rendu de PDF et la génération de reçus/documents; évite une bibliothèque lourde. |
| Graphiques | Vico Compose, version de référence consultée : 3.3.0 | Apache-2.0; gratuit | Composants Compose et graphiques adaptés à l'architecture choisie. |

Dépendances d'architecture retenues : Room pour la base locale, WorkManager pour les tâches persistantes, CameraX pour l'aperçu caméra et Jetpack Compose/Material 3 pour l'interface. Les composants AndroidX sont distribués sous Apache-2.0. Les versions exactes de ces dépendances seront centralisées et verrouillées lors de l'implémentation.

Un inventaire de licences tierces et les notices `THIRD_PARTY_NOTICES` seront maintenus avant toute distribution d'APK. Les licences des modèles de données doivent être contrôlées séparément de la licence du moteur qui les exécute.

## 6. Matrice de versions de référence au 1er novembre 2026

| Composant | Référence retenue |
|---|---|
| Langage | Kotlin 2.4.21 |
| Android Gradle Plugin | 9.5.0 |
| Gradle Wrapper | 9.6.0 |
| JDK de build | 17 |
| Compose Compiler plugin | `org.jetbrains.kotlin.plugin.compose` en version identique à Kotlin |
| compileSdk / targetSdk | 36 / 36 pour les nouvelles applications et mises à jour destinées à Google Play |
| minSdk | 26, conservé comme seuil technique actuel du dépôt, à valider sur les téléphones réellement ciblés |

Le dépôt utilise actuellement AGP 8.10.1, Kotlin 2.1.20, compileSdk/targetSdk 35 et minSdk 26. Le cadrage recommande la matrice ci-dessus pour ne pas démarrer sur une chaîne déjà dépassée : AGP 9.5.0 requiert Gradle 9.6 et JDK 17; Kotlin 2.4.21 est la version stable publiée le 8 octobre 2026. Le passage à ces versions est une correction de configuration à réaliser après validation de ce document, avec le Gradle Wrapper et un build local. Il n'est pas effectué ici, car le prompt 0.1 interdit d'écrire du code/configuration avant ton accord.

## 7. Sécurité SMS et distribution

- Le chemin technique Android est le récepteur `SMS_RECEIVED_ACTION` avec `RECEIVE_SMS`; le récepteur fait un traitement court et délègue les travaux persistants à WorkManager.
- N'ajouter la permission qu'aux APK dont la fonction principale justifie réellement la gestion financière par SMS; ne pas la déclarer automatiquement pour les sept applications.
- Ne demander `READ_SMS` que si une fonction précise d'import de l'historique l'exige. La réception en temps réel et la lecture de la boîte de réception sont deux accès distincts.
- Le filtre PIN/OTP s'exécute avant toute persistance; un message contenant un PIN/OTP est écarté intégralement. Aucun SMS brut ni numéro personnel n'est transmis à un service externe.
- Google Play reconnaît notamment la « gestion financière par SMS » parmi les cas d'usage possibles, mais l'accès aux permissions SMS reste restreint, soumis à déclaration et à l'approbation de Google Play. L'éligibilité n'est donc pas garantie par le choix de Kotlin.
- La distribution directe d'APK évite l'examen Play des permissions mais ne supprime ni les exigences de consentement, ni les règles Android, ni les obligations de confidentialité.

## 8. Questions restant à trancher

1. **Distribution prévue : Google Play, APK direct privé, ou les deux ?** Cette réponse détermine le dossier d'éligibilité et de déclaration des permissions SMS pour les applications concernées.
2. Confirmer que les sept identifiants Android déjà présents dans Gradle sont définitifs avant publication. La recommandation est de les conserver tous.
3. Confirmer le maintien de `minSdk 26` après vérification sur les modèles de téléphones effectivement utilisés par les clients.

## 9. Verdict et périmètre

- **Décisions 0.1 rédigées :** pile Kotlin native, monorepo, modules et conventions, identifiants, versions, bibliothèques et licences.
- **Corrections documentaires faites :** le chemin du prompt source est identifié; la configuration Gradle existante est rapprochée des décisions cibles.
- **Non fait volontairement :** aucun code, aucun fichier Gradle, aucune migration SQL, aucun accès Supabase, aucun build, aucune CI, aucun déploiement. C'est la limite explicite du prompt 0.1 (« sans écrire de code » et accord avant le prompt 0.2).
- **Suite autorisée uniquement après ton accord écrit :** prompt 0.2 — schéma PostgreSQL commun, migrations préparées mais non appliquées.

## Références techniques consultées

- Android — SMS broadcasts : https://developer.android.com/reference/android/provider/Telephony.Sms.Intents
- Android — WorkManager et travail persistant : https://developer.android.com/develop/background-work/background-tasks/persistent
- Google Play — politique SMS et Call Log : https://support.google.com/googleplay/android-developer/answer/10208820
- Google Play — niveau d'API cible exigé : https://support.google.com/googleplay/android-developer/answer/11926878
- Android Gradle Plugin — compatibilité versions : https://developer.android.com/build/releases/about-agp
- Kotlin — historique et versions stables : https://kotlinlang.org/docs/releases.html
- ZXing — bibliothèque et licence : https://github.com/zxing/zxing
- Tesseract — moteur OCR et licence : https://github.com/tesseract-ocr/tesseract
- Tesseract tessdata_fast — modèles et licence : https://github.com/tesseract-ocr/tessdata_fast
- Vosk — API et modèles/langues/licences : https://github.com/alphacep/vosk-api et https://alphacephei.com/vosk/models
- Android — PDF : https://developer.android.com/reference/android/graphics/pdf/PdfDocument et https://developer.android.com/reference/android/graphics/pdf/PdfRenderer
- Vico — graphiques Compose et licence : https://github.com/patrykandpatrick/vico
