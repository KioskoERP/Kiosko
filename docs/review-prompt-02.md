# Revue technique — Prompt 0.2

Date : 1 novembre 2026

## Base de données et historique

Le projet Supabase présente sept migrations historiques et dix tables publiques déjà déployées. Les dix tables et leurs colonnes existantes ont été conservées. Les trois migrations du Prompt 0.2 sont additives, avec les versions 20261101130000, 20261101130100 et 20261101130200.

Les tables historiques organizations, profiles, organization_members, app_installations, audit_events, plans, subscriptions, payment_records, localized_content et sync_receipts ne sont pas supprimées ni recréées.

## Corrections de conception intégrées

1. user_roles utilise un UUID PK non nullable; les index uniques partiels séparent les portées globale, organisation et point de vente et ne concernent que les attributions actives.
2. Une FK composite (organization_id,outlet_id) interdit l'affectation d'un point de vente appartenant à une autre organisation.
3. notification_preferences, parser_rules et notifications séparent les portées globales et par application à l'aide d'index partiels.
4. Les tables mutables ont un trigger updated_at; les dates sont en timestamptz.
5. payment_matches rend transaction_id et payment_id uniques pour bloquer un double rapprochement, y compris lors d'accès concurrents.
6. plans.price_xaf est synchronisé avec price_minor; subscriptions.expires_at est synchronisé avec ends_at pour la compatibilité historique.
7. audit_log est append-only; un trigger refuse UPDATE et DELETE.
8. Toutes les nouvelles tables ont RLS activée et les privilèges de table sont explicitement retirés à anon et authenticated jusqu'aux GRANT précis du Prompt 0.3. L'exposition de la Data API est distincte des privilèges et policies et sera vérifiée au Prompt 0.3.
9. sync_queue est un schéma SQLite distinct de PostgreSQL, avec idempotence, bail, retry, conflit et dead-letter.
10. Les montants sont des bigint XAF; les taux sont numeric, jamais float.
11. Les clés de traduction FR/EN sont livrées dans les ressources XML du module partagé.

## Compatibilité historique

- profiles et organization_members restent les tables Auth/membership historiques; users et user_roles ajoutent le modèle applicatif détaillé.
- app_installations représente l'activation au niveau organisation; client_apps représente l'autorisation par client.
- audit_events et payment_records sont conservées; audit_log et payments portent le modèle métier détaillé.
- localized_content et sync_receipts sont réutilisées.
- plans et subscriptions sont étendues sans suppression des colonnes historiques.

## Contrôles réalisés

- 8 tests SQLite de sync_queue réussis.
- 7 tests de structure du lot réussis : présence et ordre des 3 migrations, transactions et délimiteurs, présence des 21 tables, marqueur préparation uniquement, concordance des clés FR/EN, révocation des privilèges API par défaut, présence de toutes les entités dans le dictionnaire.
- Total local : 15/15 tests réussis.
- Le script PostgreSQL supabase/tests/2026110113_prompt_02_schema_contract.sql contrôle les tables, colonnes, FK composites, index uniques, trigger append-only, RLS et absence de privilège SELECT pour anon/authenticated après application dans une base locale jetable.
- Les migrations ont été relues statiquement et comparées à la base historique. Le script PostgreSQL de contrat est livré pour l'environnement PostgreSQL local; il n'a pas été exécuté contre la base distante.

## Livrables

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

## Sécurité et livraison

Les trois migrations sont préparées dans GitHub, non appliquées. Aucune modification distante de schéma, donnée, policy ou fonction Supabase n'a été effectuée. Les politiques RLS détaillées et les droits précis sont l'objet du Prompt 0.3.
