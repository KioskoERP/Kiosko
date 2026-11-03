# FICHIER DE PASSATION — Kiosko — Prompt 0.8 — 2 novembre 2026

## 1. Fait

- Le moteur local d'accès distingue `ACTIVE`, `GRACE_PERIOD`, `PROVISIONAL_ACCESS`, `BLOCKED` et les états non éligibles.
- La durée de grâce est une donnée de l'abonnement (`grace_days`) ; elle n'est plus déduite du nom du palier. La borne de fin de grâce est inclusive, comme la fonction SQL serveur.
- L'état provisoire de 24 h est inclus dans le snapshot serveur, persisté localement et réutilisable sur un autre appareil après rafraîchissement authentifié.
- Le blocage arrête la synchronisation et les notifications métier, laisse l'outbox et les données locales intactes et conserve la capture locale dans la fenêtre maximale de 60 jours.
- Les calculs de forfait, remise 3 mois, prorata de montée de palier, minimum de 100 F et plafond annuel de cadeaux disposent de tests locaux.
- Le prorata de montée de palier est recalculé côté PostgreSQL depuis `expires_at` et l’horloge serveur ; `p_days_remaining` fourni par le client ne détermine jamais le prix.
- Les demandes de cadeaux `referral` et `promo` échouent volontairement tant que la relation parrain/filleul ou le code promo n’est pas validé côté serveur.
- La déclaration « J'ai payé » reste une demande de vérification : le paiement n'est jamais activé automatiquement par cette action.
- Une fonction de rétrogradation programme le nouveau palier à l'échéance et une fonction de service applique les changements arrivés à échéance.

## 2. Fichiers créés ou modifiés

- `core/shared/src/main/java/com/naxa/core/subscription/SubscriptionAccessPolicy.kt`
- `core/shared/src/main/java/com/naxa/core/subscription/SubscriptionPricing.kt`
- `core/shared/src/main/java/com/naxa/core/subscription/SubscriptionEntities.kt`
- `core/shared/src/main/java/com/naxa/core/subscription/SubscriptionAccessSnapshotRepository.kt`
- `core/shared/src/main/java/com/naxa/core/subscription/SubscriptionPaymentRepository.kt`
- `core/shared/src/main/java/com/naxa/core/ui/components/SubscriptionPaymentScreen.kt`
- `core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt` (Room v4 et migration 3→4)
- `core/shared/src/main/java/com/naxa/core/offline/OfflineSyncWorker.kt`
- `core/shared/src/main/java/com/naxa/core/notifications/KioskoFirebaseMessagingService.kt`
- `supabase/migrations/20261102140000_prompt_08_subscriptions_access.sql` (préparée, non appliquée)
- `supabase/tests/20261102140000_prompt_08_subscription_contract.sql`
- `supabase/functions/notification-dispatch/index.ts`
- `local-schema/subscription_engine.py`
- `local-schema/tests/test_prompt_08_subscription.py`
- `local-schema/tests/test_prompt_08_sql_contract.py`
- `local-schema/tests/Prompt08JvmContract.kt`

## 3. Tables, fonctions et écrans

- Tables : `subscription_access_snapshot` (Room), `subscription_payment_claims`, `subscription_provisional_access`, `subscription_gift_budgets`, `subscription_gift_reservations` (PostgreSQL, dans la migration préparée).
- Fonctions SQL : `private.subscription_access_allowed`, `public.internal_subscription_access_allowed`, `public.subscription_get_access_snapshot`, `public.subscription_submit_payment_claim`, `public.subscription_reserve_offer`, `public.subscription_grant_provisional_access`, `public.subscription_review_payment_claim`, `public.subscription_schedule_downgrade`, `private.subscription_apply_due_downgrades`, `private.subscription_release_expired_offers`.
- UI : écran de paiement/renouvellement et état bloqué avec accès au compte/paiement, compteur et callback d'export.
- Garde d'accès : outbox préservée lorsque le compte est bloqué ; la décision FCM locale échoue fermée tant que le snapshot n'a pas été installé/rafraîchi.

## 4. Décisions techniques

- Supabase est l'autorité sur la période, le statut, la grâce et l'accès provisoire. Android conserve un snapshot signé par l'authentification active et l'évalue hors ligne.
- La grâce est configurée par abonnement et exprimée en jours ; aucun `7/14` codé dans le moteur Android.
- Le contrôle d'accès inconnu est fermé par défaut. Le rafraîchissement Room doit être exécuté sur un thread IO après authentification et au retour du réseau.
- Aucun SMS, OTP, PIN ou mot de passe n'est envoyé au backend pour traiter la déclaration de paiement.

## 5. Points ouverts

- Le lien métier entre parrain et filleul et l'attribution des deux mois offerts doivent être finalisés ; le moteur de réservation ne constitue pas encore un parcours de parrainage complet.
- La validation et la consommation des codes promotionnels (règles, unicité, redemption) restent à compléter ; le serveur refuse actuellement ces réservations plutôt que d’accorder un cadeau non vérifié.
- La réception SMS Android et l'export réel sont des points d'intégration : la politique de capture et le callback d'export ne remplacent pas un receiver ni un écran d'export raccordé.
- Un ordonnanceur hébergé doit appeler les fonctions de libération des réservations expirées et d'application des rétrogradations dues.
- Le runtime de chaque APK doit installer `SubscriptionRuntimeGate`, rafraîchir `subscription_get_access_snapshot` après login/reconnexion et raccorder l'écran aux routes Auth/paramètres.
- La migration et les fonctions Supabase n'ont pas été exécutées sur PostgreSQL réel ; Deno/Edge, build Android et test appareil non exécutés.

## 6. Prochain prompt recommandé

Prompt **0.9 — Thème, charte graphique et langues** (présent dans ce lot).

## 7. Actions nécessitant l'accord explicite

- Appliquer les migrations sur Supabase hébergé ; déployer/remplacer les Edge Functions ; configurer le cron/ordonnanceur ; pousser sur GitHub ou déclencher CI ; publier les APK ; engager une dépense.

Étape terminée. J'attends ton accord avant de passer à la suivante.
