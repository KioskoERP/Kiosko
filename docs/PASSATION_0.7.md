# FICHIER DE PASSATION — Socle commun Kiosko — Prompt 0.7 — 2026-11-02

## 1. Fait

- Générateur de liens `wa.me` HTTPS avec texte prérempli UTF-8, chemin sans numéro destinataire et encodage vérifié.
- Modèles WhatsApp FR/EN éditables avec variables `name`, `amount`, `date`, `app`, `summary`.
- Filtre appliqué avant sauvegarde, après substitution et avant ouverture WhatsApp ; PIN, OTP, mots de passe, jetons, codes numériques ambigus et téléphones reconnus sont refusés.
- Moteur de briefings matin 07:00 et soir à l'heure choisie, par utilisateur/application et fuseau.
- Contrats des quatre sections (chiffres clés, alertes, tâches, échéances) déclarés pour les sept applications.
- Notifications locales avec action explicite « Envoyer sur WhatsApp » ; l'utilisateur choisit le destinataire et envoie lui-même.
- Room étendu par migration 2→3 et quatre tables locales ; reprise après redémarrage/changement d'heure/fuseau.
- Migration PostgreSQL 0.7 et contrat SQL livrés, non appliqués.
- Tests locaux consolidés : 117/117 Python, 10 assertions Kotlin JVM, migration Room SQL jouée en SQLite mémoire, 182 clés FR/EN en parité.

## 2. Fichiers créés ou modifiés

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
- `core/shared/src/main/java/com/naxa/core/notifications/WhatsAppPreparedMessage.kt`
- `core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt`
- `core/shared/src/main/AndroidManifest.xml`
- `core/shared/src/main/res/values/strings.xml`
- `core/shared/src/main/res/values-en/strings.xml`
- `supabase/migrations/20261102130000_prompt_07_whatsapp_briefings.sql`
- `supabase/tests/20261102130000_prompt_07_whatsapp_briefings_contract.sql`
- `local-schema/briefing_local.sql`
- `local-schema/briefing_engine.py`
- `local-schema/tests/test_prompt_07_whatsapp_briefings.py`
- `local-schema/tests/kotlin/Prompt07JvmContract.kt`
- `README_PATCH.md`
- `docs/EXECUTION_0.7_WHATSAPP_BRIEFINGS.md`
- `docs/RESULTATS_TESTS_0.4_0.7.md`
- présent fichier

## 3. Tables, fonctions et écrans créés

**PostgreSQL préparé :** `public.briefing_preferences`, `public.whatsapp_message_templates` (RLS et six policies own-user/app).

**Room/SQLite :** `briefing_preferences_local`, `whatsapp_templates_local`, `briefing_sections_local`, `briefing_runs_local`.

**Fonctions/classes :** `WhatsAppMessageSecurity`, `WhatsAppTemplateEngine`, `WhatsAppLinkBuilder`, `BriefingEngine`, `AppBriefingContracts`, `BriefingSchedule`, `BriefingRepository`, `BriefingWorkScheduler`, `BriefingWorker`, `BriefingNotificationPublisher`, `BriefingShareReceiver`, `BriefingTimeChangeReceiver`.

**Composables :** `BriefingSettingsScreen`, `WhatsAppTemplateEditor`.

## 4. Décisions techniques retenues

- Le lien `wa.me` ne contient jamais un numéro destinataire ; aucune transmission automatique n'est effectuée.
- Les données de section et le message de briefing restent sur l'appareil ; seules préférences et templates sont candidates à la synchronisation.
- WorkManager utilise des OneTimeWorkRequest uniques et auto-chaînés pour calculer le prochain horaire local ; les mises à jour utilisent REPLACE et l'initialisation KEEP pour ne pas annuler un travail déjà en cours.
- Le travail reste différable par Android : Doze et politiques OEM peuvent retarder l'heure réelle ; pas de promesse de déclenchement à la minute exacte.
- Les filtres de sécurité sont exécutés à plusieurs niveaux et refusent les données ambiguës.
- Les modèles et dates sont localisés FR/EN ; les montants sont des entiers XAF formatés.

## 5. Points ouverts

- Raccorder les sources métier de chacune des sept apps à `BriefingRepository.publishLocalSections`.
- Raccorder les deux écrans Compose à la navigation des sept APK.
- Raccorder la synchronisation `pending_sync` des préférences/templates au runtime Auth/sync.
- Exécuter les migrations 0.2→0.7 et contrats sur PostgreSQL 17 jetable.
- Compiler Room/Compose/WorkManager/KAPT et tester les notifications sur appareils Android, notamment Android 13+.
- Vérifier manuellement l'ouverture WhatsApp/contact picker sur un appareil où WhatsApp est installé.
- Projet Supabase distant inchangé : migrations 0.2→0.7 non appliquées ; aucun déploiement ou push réalisé.

## 6. Prochain prompt recommandé

**Prompt 0.8 — Abonnement, paiements et blocage**, après recette PostgreSQL locale 0.2→0.7 et raccordement des repositories métier aux sections du briefing.

## 7. Actions qui demandent un accord explicite

- Appliquer une migration au projet Supabase hébergé.
- Déployer une Edge Function ou un ordonnanceur serveur.
- Configurer un fournisseur externe ou des secrets hébergés.
- Pousser GitHub, déclencher CI, créer branche/PR ou publier APK.
- Engager toute dépense.

**Étape terminée. J'attends ton accord avant de passer à la suivante.**
