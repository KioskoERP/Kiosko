# Exécution Prompt 0.7 — WhatsApp et briefings

**Date :** 2 novembre 2026  
**État du lot :** livrables locaux préparés ; contrôles demandés exécutés au niveau du moteur pur, du contrat local et du schéma SQLite.  
**Intégration Android/PostgreSQL hébergée :** non certifiée.

## 1. Fonctionnalités livrées

### Générateur WhatsApp

- `WhatsAppTemplateEngine` remplace les variables `{{name}}`, `{{amount}}`, `{{date}}`, `{{app}}`, `{{summary}}`.
- Les modèles modifiables sont propres à l'utilisateur, à l'application et à la langue (`fr` ou `en`).
- Les montants sont formatés en XAF entier, sans `Float`/`Double`.
- `WhatsAppLinkBuilder` effectue l'encodage UTF-8 et produit `https://wa.me/?text=...`.
- Le lien ne contient pas de destinataire : l'utilisateur choisit le contact dans WhatsApp et valide l'envoi dans l'application WhatsApp.

### Filtre de sécurité

Le même principe de validation est appliqué au texte du modèle, après substitution des variables, au briefing composé et juste avant l'ouverture de WhatsApp. Le filtre refuse :

- les termes explicites liés au PIN, OTP, mot de passe, code secret, jeton ou code d'accès ;
- les séquences numériques ambiguës de 4 à 8 chiffres, sauf années 1900–2099 ;
- les numéros téléphoniques internationaux et mobiles camerounais reconnus par les motifs locaux.

Les montants doivent être formatés avec séparateurs (par exemple `45 000 F`) et les dates écrites en toutes lettres pour ne pas ressembler à des codes. Le moteur refuse aussi les messages vides ou de plus de 4096 caractères.

### Briefings

- Matin : 07:00, fixe.
- Soir : horaire local choisi par l'utilisateur au format strict `HH:mm`.
- Sections : chiffres clés, alertes, tâches, échéances.
- Contrats déclarés pour Kiosko, Bootik, Zipple, NAXA Services, CotiZ, Loyable et NAXA Hotel.
- Les instantanés de section et journaux de lancement sont conservés localement dans Room.
- Notification locale avec action explicite « Envoyer sur WhatsApp ».
- Chaîne WorkManager unique par utilisateur/application/type, exécution différée initiale, auto-programmation de la prochaine occurrence, restauration après démarrage, changement d'heure ou de fuseau.
- Le travail est hors connexion ; pas de contrainte réseau dans le worker.

## 2. Fichiers créés

### Kotlin / Compose / Room

- `core/shared/src/main/java/com/naxa/core/briefing/WhatsAppMessageSecurity.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/WhatsAppTemplateEngine.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingEngine.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingSchedule.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingEntities.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingDao.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingRepository.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingWorkScheduler.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingNotificationPublisher.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingSettingsScreen.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingTimeChangeReceiver.kt`
- `core/shared/src/main/java/com/naxa/core/briefing/BriefingTitleResources.kt`
- `core/shared/src/main/java/com/naxa/core/notifications/WhatsAppPreparedMessage.kt` (sécurisation et réutilisation du contact picker)
- `core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt` (Room 2→3, quatre entités/DAO)
- `core/shared/src/main/AndroidManifest.xml` (receiver de partage, receiver de restauration et permission de démarrage)
- `core/shared/src/main/res/values/strings.xml`
- `core/shared/src/main/res/values-en/strings.xml`
- `core/shared/build.gradle.kts` (dépendances Room/WorkManager déjà préparées dans le lot précédent)

### SQL / schéma local / tests

- `supabase/migrations/20261102130000_prompt_07_whatsapp_briefings.sql`
- `supabase/tests/20261102130000_prompt_07_whatsapp_briefings_contract.sql`
- `local-schema/briefing_local.sql`
- `local-schema/briefing_engine.py`
- `local-schema/tests/test_prompt_07_whatsapp_briefings.py`
- `local-schema/tests/kotlin/Prompt07JvmContract.kt`

### Documentation

- `docs/EXECUTION_0.7_WHATSAPP_BRIEFINGS.md`
- `docs/RESULTATS_TESTS_0.4_0.7.md`
- `docs/PASSATION_0.7.md`

## 3. Tables, fonctions et écrans

**Tables PostgreSQL préparées (non appliquées) :**
- `public.briefing_preferences` — horaires, fuseau et langue par utilisateur/application.
- `public.whatsapp_message_templates` — modèles FR/EN personnalisables par utilisateur/application.

**Tables SQLite/Room locales :**
- `briefing_preferences_local`
- `whatsapp_templates_local`
- `briefing_sections_local`
- `briefing_runs_local`

Les tables PostgreSQL sont sous RLS, avec six policies propres à l'utilisateur et à l'application active. Les corps métier de briefing restent locaux et ne sont pas stockés dans Supabase.

**Services/fonctions Kotlin :**
- `WhatsAppMessageSecurity.isSafe/requireSafe`
- `WhatsAppTemplateEngine.render/formatXaf`
- `WhatsAppLinkBuilder.build`
- `BriefingEngine.compose`
- `AppBriefingContracts.require`
- `BriefingSchedule.parseTime/nextRun/delayMillis`
- `BriefingRepository.ensureDefaults/savePreferences/publishLocalSections/saveWhatsAppTemplate`
- `BriefingWorkScheduler.schedule/scheduleNext/rescheduleAll`
- `BriefingWorker`
- `BriefingNotificationPublisher`
- `BriefingShareReceiver`
- `BriefingTimeChangeReceiver`

**Écrans Compose :**
- `BriefingSettingsScreen`
- `WhatsAppTemplateEditor`

## 4. Décisions techniques

- `wa.me` sans numéro dans le chemin : aucun numéro destinataire n'est exposé dans le lien ; la sélection et l'envoi restent humains.
- Filtre prudent après interpolation, avec refus des codes numériques non libellés également ; les nombres XAF sont groupés et les dates écrites en toutes lettres.
- Briefing et contenu métier gardés sur le téléphone ; seules préférences et templates sont candidats à synchronisation.
- WorkManager OneTimeWorkRequest unique avec auto-chaînage : une tâche quotidienne précise le prochain délai local sans flex périodique qui pourrait déclencher plusieurs minutes avant l'heure choisie.
- `KEEP` à l'ouverture/au contrôle initial pour ne pas interrompre un worker en cours ; `REPLACE` lors d'une modification d'horaire ou restauration de fuseau ; `APPEND_OR_REPLACE` pour ajouter la prochaine occurrence à la chaîne courante.
- Le worker attend la confirmation d'enregistrement de la tâche suivante avant de marquer le briefing courant comme terminé.
- La planification WorkManager reste différable : Android/Doze/économies OEM peut décaler l'heure réelle ; aucune garantie de minute exacte n'est revendiquée.
- L'exécution est idempotente par clé utilisateur/application/type/date locale.

## 5. Limites et points ouverts

- Le moteur et les contrats de sections sont livrés, mais chaque dépôt métier des sept apps doit encore appeler `publishLocalSections` avec ses chiffres, alertes, tâches et échéances réels. Les sections vides affichent le message localisé prévu.
- `BriefingSettingsScreen` et `WhatsAppTemplateEditor` doivent être raccordés à la navigation de chacune des sept applications.
- La synchronisation réseau des deux tables 0.7 (préférences et modèles) doit être raccordée au runtime Auth/synchronisation ; le patch prépare la migration, le stockage local et les marqueurs `pending_sync` mais n'invente pas de service de synchronisation non présent dans le projet.
- Un test PostgreSQL 17 doit appliquer les migrations 0.2→0.7 sur une base jetable puis exécuter les six contrats correspondants. `psql`/Docker ne sont pas disponibles ici.
- Gradle/Android SDK/adb ne sont pas disponibles : pas de compilation KAPT/Room/Compose, APK ou test appareil.
- Les envois WhatsApp réels ne sont pas automatisés et ne sont pas testés ; l'action ouvre uniquement le contact picker avec texte prérempli.
- Les paramètres de notification Android 13+ doivent être accordés par l'utilisateur ; WorkManager peut être retardé par le système ou les restrictions du constructeur.
- Aucune migration Supabase hébergée, aucun déploiement serveur et aucun push GitHub ne sont exécutés.

## 6. Suite recommandée

**Prompt 0.8 — Abonnement, paiements et blocage**, après la recette PostgreSQL locale 0.2→0.7 et le raccordement des repositories métier aux sections de briefings.

## 7. Actions nécessitant accord explicite

- Appliquer une migration sur Supabase hébergé ;
- Déployer ou remplacer des Edge Functions, tâches/cron ou configurations hébergées ;
- Configurer des services externes ou secrets ;
- Pousser sur GitHub, déclencher CI, publier les APKs, créer une branche ou une PR ;
- Engager une dépense ou activer un service payant.

**Étape terminée. J'attends ton accord avant de passer à la suivante.**
