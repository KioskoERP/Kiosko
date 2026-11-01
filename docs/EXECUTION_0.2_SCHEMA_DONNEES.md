# Exécution Prompt 0.2 — Schéma de données commun

Date : 1 novembre 2026  
État : **TERMINÉ — LIVRABLES PRÉPARÉS**  
Périmètre : schéma PostgreSQL commun, migrations ordonnées non appliquées, file locale SQLite, dictionnaire, textes FR/EN, tests et passation.

## Résultat livré

Trois migrations additives sont prêtes dans supabase/migrations :

1. 20261101130000_prompt_02_shared_foundation.sql — organizations étendue, outlets, users, roles, user_roles, devices, clients, client_apps, sales_reps et partners.
2. 20261101130100_prompt_02_subscriptions_and_payments.sql — plans et subscriptions étendues; payments, payment_matches, promo_codes, referrals et partner_commissions.
3. 20261101130200_prompt_02_cross_cutting.sql — notifications et préférences, audit_log append-only, app_versions, parser_rules, support_tickets et backups.

Le fichier local-schema/sync_queue.sql fournit la file Room/SQLite, distincte de PostgreSQL. Le dictionnaire décrit les entités, leurs colonnes, contraintes, index, compatibilités historiques et le cycle de synchronisation. Les ressources françaises et anglaises sont livrées dans core/shared.

## Compatibilité avec l'historique

La base Supabase avait déjà sept migrations enregistrées et dix tables publiques. Les trois migrations 0.2 sont strictement additives et portent des versions postérieures. Elles étendent organizations, plans et subscriptions; elles conservent les autres tables historiques et leurs colonnes.

Les anciennes colonnes plans.price_minor et subscriptions.ends_at restent présentes et sont synchronisées avec price_xaf et expires_at. Aucune table historique n'est supprimée.

## Contrôles locaux

Rapport détaillé : [docs/RESULTATS_TESTS_0.2.md](RESULTATS_TESTS_0.2.md).

- Tests SQLite de sync_queue : 8/8 réussis.
- Tests de structure des migrations, ressources et dictionnaire : 7/7 réussis.
- Total local : **15/15 tests réussis**.
- Les tests couvrent les contraintes de la file, l'idempotence, les états et tentatives, les index, les transactions et délimiteurs des migrations, la présence des tables, les fichiers préparés uniquement, les droits API révoqués par défaut et la parité FR/EN.
- Le script de contrat PostgreSQL est livré dans supabase/tests/2026110113_prompt_02_schema_contract.sql. Il vérifie tables, colonnes, FK composées, index de rapprochement unique, trigger append-only, RLS et absence de privilège SELECT aux rôles anon/authenticated.
- La revue SQL est statique et s'appuie sur les structures réellement déjà déployées. Le script de contrat sera exécuté dans l'environnement PostgreSQL local jetable lors de la recette SQL.

## Sécurité

Toutes les nouvelles tables publiques activent RLS et révoquent explicitement les privilèges de table d'anon et authenticated. Le Prompt 0.3 fournira les GRANT précis et les policies par rôle/portée. Les payloads non expurgés, SMS bruts, PIN/OTP et secrets sont exclus des colonnes métier. audit_log est append-only.

## Livrables déposés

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

## Clôture

**PROMPT 0.2 — TERMINÉ.** Le schéma commun, les migrations préparées, la file locale, le dictionnaire, les textes FR/EN, les tests et les documents de passation sont livrés. Les migrations restent non appliquées à Supabase.
