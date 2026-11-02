# Exécution Prompt 0.6 — Notifications communes

**Date :** 2 novembre 2026  
**État du lot local :** livré et contrôles locaux exécutés.  
**État d'intégration hébergée/appareils :** non certifié, prérequis externes non installés.

## Périmètre implémenté

- Notifications locales et centre hors connexion en Room.
- FCM HTTP v1 en message de données haute priorité ; le serveur filtre le payload et conserve les secrets.
- Préparation d'un message WhatsApp avec partage explicite par l'utilisateur ; aucune transmission automatique ni SMS payant.
- Cinq catégories/canaux : Critique, Opérations, Abonnement, Information, Coaching IA.
- Anti-doublon par `(user_id, app_key, event_key)` sur le stockage local et par index unique partiel côté serveur.
- Réarmement d'alerte avec séquence persistée après retour sous seuil.
- Préférences par catégorie et heures calmes avec fuseau IANA ; alerte critique non désactivable et prioritaire.
- Jeton FCM lié à l'appareil et à la session courante, rotation, révocation préalable à la déconnexion.
- Centre d'inbox avec accusés par appareil, état reçu/lu/action faite et relecture idempotente des reçus perdus après coupure.
- Trigger d'enqueue des livraisons par appareil, retries/backoff et dispatcher interne.
- Santé de l'application, demande de permission Android 13+ depuis l'assistant de premier lancement et depuis l'écran Santé, batteries/activité en arrière-plan et guide par constructeur.

## Modèle de sécurité

- Les fonctions `fcm-token-register`, `fcm-token-revoke`, `notification-receipt`, `notification-inbox` et `notification-preference-save` exigent JWT, `auth.getUser()`, `session_id` et couple appareil/session actif.
- `notification-dispatch` exige le bearer service exact et n'est pas appelé par un client Android.
- `notification_deliveries` a RLS activée et aucun privilège `anon`/`authenticated`; accès au service uniquement.
- Les préférences sont stockées localement immédiatement et synchronisées ensuite. Chaque ligne locale porte un horodatage epoch-millisecond et un indicateur `pending_sync`; une valeur locale non synchronisée n'est jamais écrasée par une photo serveur périmée. Les préférences serveur plus récentes ne remplacent que les lignes locales propres. Les réglages applicatifs spécifiques priment sur les réglages globaux.
- Le centre récupère les événements par clé technique opaque. Les reçus « reçu », « lu » et « action faite » sont rejoués après une coupure réseau. La progression par appareil est atomique et monotone dans `public.advance_notification_receipt` (SECURITY INVOKER, EXECUTE réservé à `service_role`) pour empêcher une course qui ferait régresser `action_done` vers `read`.
- Le dispatcher prend un bail atomique de deux minutes par appareil (`queued` → `processing`); une livraison bloquée est récupérable après expiration du bail. Les retries utilisent le même identifiant de notification/appareil.
- Le jeton FCM serveur n'est jamais utilisé pour rediriger les appels OAuth : `token_uri` est épinglé à `https://oauth2.googleapis.com/token`.
- Le payload push n'inclut pas les données métier, informations client ou montants.

## Fichiers

### Migration et contrat SQL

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
- `core/shared/src/main/java/com/naxa/core/notifications/KioskoFirebaseMessagingService.kt`
- `LocalNotificationPublisher.kt`
- `NotificationCenterScreen.kt`
- `NotificationDao.kt`
- `NotificationEntities.kt`
- `NotificationHealthScreen.kt`
- `NotificationNetwork.kt`
- `NotificationPolicy.kt`
- `NotificationPreferencesScreen.kt`
- `NotificationRepository.kt`
- `NotificationSetupState.kt`
- `WhatsAppPreparedMessage.kt`
- Ressources FR/EN dans `core/shared/src/main/res/values*/strings.xml`.

### Build Firebase

- `build.gradle.kts`
- `app/build.gradle.kts`
- `apps/bootik/build.gradle.kts`
- `apps/zipple/build.gradle.kts`
- `apps/naxa-services/build.gradle.kts`
- `apps/cotiz/build.gradle.kts`
- `apps/loyable/build.gradle.kts`
- `apps/naxa-hotel/build.gradle.kts`

Le plugin Google Services est conditionnel à la présence du vrai fichier `google-services.json` du module.

## Recette locale

Le moteur de référence Python vérifie anti-doublon, livraison locale hors connexion, plages horaires traversant minuit, fuseaux invalides, priorité critique, réarmement, rotation/révocation jeton, statuts, et validation du partage WhatsApp. Les tests statiques contrôlent les contrats Android/Edge/SQL et la parité FR/EN.

**Les tests SQL du moteur PostgreSQL sont livrés mais non exécutés.** Les tests de runtime Deno et le build APK Gradle n'ont pas été exécutés faute de binaires/environnement dans cette session. Les tests TypeScript sont un contrôle strict `tsc` sur la surface typée, pas une exécution de la runtime Deno.

## Prérequis ouverts à la mise en service

- Brancher Auth Android et appeler `NotificationRuntime.install` après login pour chacun des sept produits.
- Placer `NotificationFirstRunGate` dans la navigation d'entrée et raccorder les actions du centre à une liste blanche d'actions métier.
- Enregistrer les sept application IDs dans Firebase, placer leurs fichiers réels `google-services.json` et configurer les secrets serveur.
- Installer le déclencheur périodique protégé de `notification-dispatch`.
- Appliquer les migrations 0.2–0.6 dans une base PostgreSQL locale jetable et exécuter les cinq contrats de schéma/scénarios pertinents.
- Builder et tester les sept APK sur Android 8+, Android 13+ et appareils/OEM ciblés.

Aucune configuration hébergée, migration distante, publication APK, déploiement Edge ou CI n'a été exécuté.
