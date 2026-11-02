# FICHIER DE PASSATION — Socle commun Kiosko — Prompt 0.6 — 2026-11-02

## 1. Fait

- Les quatre voies demandées sont préparées : notifications locales, FCM data-only, message WhatsApp préparé à confirmer dans le Sharesheet et centre intégré.
- Les cinq catégories et leurs canaux Android sont créés; la priorité critique n'est pas désactivable et contourne les heures calmes.
- L'anti-doublon repose sur une clé stable; les seuils sont réarmés après retour à la normale puis nouveau franchissement.
- Les préférences par catégorie, fuseau IANA et heures calmes sont conservés localement et synchronisés avec horodatage epoch et drapeau de synchronisation en attente.
- Les modifications locales non synchronisées ne sont pas écrasées par une réponse serveur ancienne; une version serveur plus récente n'est appliquée qu'aux lignes locales propres.
- Le cycle FCM prévoit enregistrement, rotation et révocation avant sign-out, liés à la session et à l'appareil actifs.
- Les livraisons sont suivies par appareil; le dispatcher utilise un bail atomique récupérable et un backoff pour les erreurs transitoires.
- Les reçus reçu/lu/action faite sont avancés dans une fonction SQL atomique monotone, afin d'éviter une régression lors d'appels concurrents.
- Le centre ne republie pas les notifications historiques pendant sa synchronisation; les reçus locaux sont rejoués après reconnexion.
- L'écran Santé, le guide OEM et le wizard de premier lancement, y compris la demande `POST_NOTIFICATIONS` Android 13+, sont fournis.
- Les messages WhatsApp préparés sont filtrés contre les secrets, mots de passe, PIN et OTP; aucune transmission automatique ou SMS payant n'est déclenché.
- Contrôles locaux consolidés : **76/76 tests Python réussis**, `tsc` strict sur 16 fonctions, 10 assertions Kotlin JVM et parité exacte de 135 clés FR/EN.

## 2. Fichiers créés ou modifiés

### Migration et test SQL
- `supabase/migrations/20261102120000_prompt_06_notifications.sql`
- `supabase/tests/20261102120000_prompt_06_notifications_contract.sql`

### Edge Functions
- `supabase/functions/_shared/fcm.ts`
- `supabase/functions/_shared/notification_auth.ts`
- `supabase/functions/fcm-token-register/index.ts`
- `supabase/functions/fcm-token-revoke/index.ts`
- `supabase/functions/notification-receipt/index.ts`
- `supabase/functions/notification-inbox/index.ts`
- `supabase/functions/notification-preference-save/index.ts`
- `supabase/functions/notification-dispatch/index.ts`
- `supabase/config.toml`

### Android partagé
- `core/shared/src/main/AndroidManifest.xml`
- `core/shared/src/main/java/com/naxa/core/notifications/*`
- `core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt` (migration Room 1→2)
- `core/shared/src/main/res/values/strings.xml`
- `core/shared/src/main/res/values-en/strings.xml`
- `core/shared/build.gradle.kts`
- `build.gradle.kts`
- `app/build.gradle.kts` et `apps/*/build.gradle.kts` (Google Services conditionnel à un fichier réel)

### Tests et documentation
- `local-schema/notification_engine.py`
- `local-schema/tests/test_prompt_06_notifications.py`
- `local-schema/tests/test_prompt_06_contract.py`
- `docs/EXECUTION_0.6_NOTIFICATIONS.md`
- `docs/FCM_SETUP_REQUIRED.md`
- `docs/RESULTATS_TESTS_0.4_0.6.md`
- présent fichier

## 3. Tables, fonctions et écrans

**Tables existantes étendues :** `public.devices`, `public.notification_preferences`, `public.notifications`.

**Table ajoutée :** `public.notification_deliveries` avec RLS activée et accès réservé aux fonctions serveur/service_role.

**SQL :**
- `private.queue_notification_deliveries()` — crée une livraison par appareil éligible à l'insertion d'une notification.
- `public.advance_notification_receipt(uuid,uuid,uuid,text)` — SECURITY INVOKER, exécution réservée à `service_role`, progression atomique/monotone des reçus.
- `private.notification_event_key(text,integer)` — fabrique une clé de seuil stable avec séquence de réarmement.

**Edge Functions :** `notification-dispatch`, `notification-inbox`, `notification-preference-save`, `notification-receipt`, `fcm-token-register`, `fcm-token-revoke`.

**Android :** `KioskoFirebaseMessagingService`, `LocalNotificationPublisher`, `NotificationRepository`, `NotificationCenterScreen`, `NotificationPreferencesScreen`, `NotificationHealthScreen`, `NotificationSetupWizard`, `NotificationFirstRunGate`.

## 4. Décisions techniques

- Les données et alertes restent utilisables hors réseau; Room est la source locale du centre.
- Les pushes FCM sont data-only et limités aux identifiants opaques, catégories et clés de traduction; aucune donnée métier, coordonnées ou montant n'est inclus.
- Les secrets Google et Supabase restent uniquement côté Edge Function.
- Le `token_uri` OAuth Google est épinglé à `https://oauth2.googleapis.com/token`; les payloads utilisateur ne contrôlent pas la destination réseau.
- La clé de préférence locale utilise un horodatage epoch en millisecondes pour éviter les comparaisons lexicales de fuseaux/offsets.
- `pending_sync` protège les changements hors ligne contre un snapshot serveur obsolète; une modification concurrente pendant un upload conserve son indicateur en attente.
- Un bail atomique par livraison/appareil évite que deux workers envoient la même ligne simultanément; un bail expiré permet la reprise après arrêt.
- Les reçus sont traités par une fonction SQL atomique pour garantir la monotonie même lorsque `read` et `action_done` arrivent concurremment.
- Les alertes critiques sont toujours actives; les autres catégories respectent choix et heures calmes.
- WhatsApp est un texte préparé que l'utilisateur revoit et envoie lui-même.
- Google Services ne s'active dans chaque APK qu'avec son véritable `google-services.json`.

## 5. Points ouverts

- PostgreSQL local jetable absent : les migrations et contrats SQL 0.2→0.6 restent à exécuter sur un vrai moteur PostgreSQL 17.
- Deno absent : les fonctions ont passé `tsc --noEmit --strict`, mais n'ont pas été exécutées avec Deno ni testées via HTTP.
- Gradle, Gradle Wrapper et Android SDK absents : aucun APK ni compilateur Room/Compose exécuté.
- Les sept `google-services.json`, le projet Firebase, le compte de service et les secrets Edge n'ont pas été fournis/configurés.
- Le déclencheur périodique sécurisé de `notification-dispatch` doit être installé dans un environnement approuvé.
- Les sept `MainActivity` ne sont pas encore intégrées au runtime de session Auth, au gate de premier lancement et aux écrans communs; le README décrit les points d'injection requis.
- Le projet Supabase distant reste inchangé et ne contient pas les migrations 0.2–0.6; l'objet de branche Supabase `main` signale encore `MIGRATIONS_FAILED` alors que le projet principal est `ACTIVE_HEALTHY`.

## 6. Prochain prompt recommandé

**Prompt 0.7 — WhatsApp et briefings matin/soir**, après la recette PostgreSQL des migrations et le raccordement Auth Android/FCM, afin d'utiliser le filtre WhatsApp déjà préparé et la base locale.

## 7. Actions qui demandent un accord écrit explicite

- Appliquer une migration sur Supabase hébergé, y compris les versions 0.2→0.6.
- Déployer/remplacer une Edge Function ou configurer un ordonnanceur hébergé.
- Créer/configurer un projet Firebase, enregistrer les sept APKs ou injecter des secrets dans un environnement externe.
- Pousser des commits sur GitHub, déclencher CI, créer une branche/PR, publier les APKs ou effectuer toute action payante.

**Étape terminée. J'attends ton accord avant de passer à la suivante.**
