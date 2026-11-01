# Kiosko — Continuité

Mise à jour : 1 novembre 2026  
Source unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Étapes terminées

### Prompt 0.1 — Cadrage technique
- Décisions : docs/DECISIONS_TECHNIQUES_0.1.md.
- Passation : docs/PASSATION_0.1.md.
- Kotlin natif/Compose, monorepo, noyau partagé, sept APK et distribution privée directe.

### Prompt 0.2 — Schéma de données commun
- Rapport : docs/EXECUTION_0.2_SCHEMA_DONNEES.md.
- Passation : docs/PASSATION_0.2.md.
- Dictionnaire : docs/data-dictionary.md.
- Revue : docs/review-prompt-02.md.
- Trois migrations additives : 20261101130000, 20261101130100, 20261101130200.
- Tables créées : outlets, users, roles, user_roles, devices, clients, client_apps, sales_reps, partners, payments, payment_matches, promo_codes, referrals, partner_commissions, notifications, notification_preferences, audit_log, app_versions, parser_rules, support_tickets, backups.
- Tables étendues : organizations, plans, subscriptions.
- File locale SQLite : local-schema/sync_queue.sql.
- Ressources FR/EN dans core/shared/src/main/res/values et values-en.
- Tests locaux : 15/15 passés.
- Script de contrat PostgreSQL : supabase/tests/2026110113_prompt_02_schema_contract.sql.
- Les migrations 0.2 sont préparées dans GitHub, non appliquées à Supabase.

## Décisions de sécurité et de compatibilité
- Migrations additives : les sept versions historiques et dix tables initiales sont préservées.
- RLS est activée sur toutes les nouvelles tables.
- Les privilèges de table anon/authenticated sont révoqués sur les nouvelles tables; Prompt 0.3 définira GRANT minimaux et policies.
- plans.price_xaf et subscriptions.expires_at restent compatibles avec price_minor et ends_at.
- payment_matches empêche le double rapprochement par unicité de transaction et paiement.
- audit_log est append-only.
- Les montants sont en bigint XAF; sync_queue utilise un operation_id idempotent.

## Reprise recommandée
**Prompt 0.3 — Sécurité des données et règles RLS.** Définir les fonctions helper, policies SELECT/INSERT/UPDATE/DELETE par rôle et portée, limiter les accès admin aux agrégats/abonnements, puis écrire les tests SQL.

## Autorisations
- Aucune migration 0.2 n'a été appliquée; toute application ultérieure au projet Supabase requiert une autorisation écrite spécifique.
- Pas de CI, publication, déploiement, dépense ni autre mutation distante sans accord explicite.
