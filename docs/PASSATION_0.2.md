# FICHIER DE PASSATION — Socle commun — Prompt 0.2 — 2026-11-01

## 1. Fait

- Schéma PostgreSQL commun livré sous forme de trois migrations additives ordonnées.
- Tables des comptes, organisations, points de vente, utilisateurs, rôles, appareils, clients, autorisations d'apps, commerciaux et partenaires préparées.
- Modèle plans, abonnements, paiements, rapprochements, promotions, parrainages et commissions livré.
- Modèle notifications, préférences, audit, versions APK, règles parser, support et sauvegardes livré.
- File locale SQLite/Room sync_queue livrée avec idempotence, bail de traitement, retry, conflit et dead-letter.
- Dictionnaire complet et ressources FR/EN livrés.
- 15 tests locaux sur 15 réussis; résultats : docs/RESULTATS_TESTS_0.2.md.
- Script de contrat PostgreSQL livré pour la recette SQL locale.
- Historique existant et colonnes legacy conservés.

## 2. Fichiers créés ou modifiés

- supabase/migrations/20261101130000_prompt_02_shared_foundation.sql
- supabase/migrations/20261101130100_prompt_02_subscriptions_and_payments.sql
- supabase/migrations/20261101130200_prompt_02_cross_cutting.sql
- supabase/tests/2026110113_prompt_02_schema_contract.sql
- local-schema/sync_queue.sql
- local-schema/tests/test_sync_queue.py
- local-schema/tests/test_prompt_02_migrations_structure.py
- core/shared/src/main/res/values/strings.xml
- core/shared/src/main/res/values-en/strings.xml
- docs/data-dictionary.md
- docs/localization-prompt-02.md
- docs/review-prompt-02.md
- docs/EXECUTION_0.2_SCHEMA_DONNEES.md
- docs/PASSATION_0.2.md
- docs/EXECUTION_BASELINE.md
- docs/MATRICE_TRAÇABILITE_INITIALE.md
- README.md, STATUS.md et CONTINUITY.md

## 3. Tables, fonctions et écrans

**Tables créées :** outlets, users, roles, user_roles, devices, clients, client_apps, sales_reps, partners, payments, payment_matches, promo_codes, referrals, partner_commissions, notifications, notification_preferences, audit_log, app_versions, parser_rules, support_tickets, backups.

**Tables étendues :** organizations, plans, subscriptions.

**Tables historiques conservées :** profiles, organization_members, app_installations, audit_events, payment_records, localized_content, sync_receipts.

**Fonctions et triggers :** set_updated_at(), sync_plan_price_columns(), sync_subscription_expiry_columns(), reject_audit_log_mutation(); triggers updated_at, synchronisation des colonnes historiques et audit append-only.

**File locale :** sync_queue dans SQLite/Room. Aucun écran Android n'est prévu dans le prompt 0.2.

## 4. Décisions techniques

- Migrations additives après l'historique existant, sans réécriture des migrations déployées.
- Codes produits contrôlés par l'enum kiosko_app_key.
- user_roles utilise une PK UUID, des index partiels par portée et une FK composite pour sécuriser la relation organisation/point de vente.
- Index partiels pour préférences, notifications et parser rules à portée globale ou application.
- Colonnes legacy price_minor et ends_at conservées et synchronisées.
- Unicité du paiement et de la transaction au rapprochement.
- audit_log append-only.
- RLS activée et privilèges anon/authenticated révoqués sur les nouvelles tables; les GRANT précis et policies arrivent au Prompt 0.3.
- Montants XAF en bigint; taux en numeric.
- sync_queue locale, payload expurgé et operation_id idempotent.

## 5. Suite fonctionnelle transmise

- Prompt 0.3 : helpers, RLS, droits SQL précis, rôles et isolation entre organisations/points de vente.
- Prompt 0.4 : provisionnement administrateur et correspondance users / profiles / auth.users.
- Prompt 0.5 : intégration Room/WorkManager, reprise, synchronisation, idempotence et résolution des conflits.
- Les opérations de code promo doivent incrémenter redemption_count de façon atomique.
- Les paiements externes doivent utiliser une allowlist de champs provider et un rapprochement transactionnel.
- Le registre backups référence un objet de stockage privé; il ne contient pas le fichier de sauvegarde.

## 6. Prochain prompt recommandé

**Prompt 0.3 — Sécurité des données et règles RLS.** Définir les helpers et politiques par opération, les droits GRANT minimaux, et les tests SQL d'accès autorisé/refusé par utilisateur et organisation.

## 7. Migrations et autorisations

Les trois migrations du Prompt 0.2 sont préparées dans GitHub, mais non appliquées au projet Supabase. Ne pas les appliquer sans instruction spécifique. Les outils CI, déploiement, publication d'APK, dépense et autres mutations distantes restent soumis à autorisation spécifique.

**Étape 0.2 terminée. J'attends ton accord avant de passer à la suivante.**
