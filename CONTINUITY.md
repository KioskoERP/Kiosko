# Kiosko — Document de continuité

Dernière mise à jour : 2026-11-01

## Règle prioritaire
Consulter les prompts et cahiers pertinents avant toute action projet. Après chaque action, actualiser README.md, STATUS.md et CONTINUITY.md. Ne jamais annoncer une vérification non effectuée.

## Dépôt et contraintes
- Dépôt privé : https://github.com/KioskoERP/Kiosko
- Branche autorisée : main uniquement; pas de branche ni PR.
- Aucune CI, migration appliquée, déploiement ou dépense sans accord explicite écrit.

## Décisions confirmées
- Prompt 0.1 validé explicitement par le porteur.
- Android natif Kotlin et monorepo à socle partagé pour les sept apps.
- Prompt 0.2 démarré; ses fichiers sont des brouillons de conception, non appliqués.

## État du dépôt après le commit
- Migrations proposées : supabase/migrations/0001_shared_foundation.sql, 0002_subscriptions_payments.sql, 0003_cross_cutting.sql.
- Schéma SQLite : local-schema/sync_queue.sql.
- Documentation : docs/data-dictionary.md et docs/localization-prompt-02.md.
- README.md et STATUS.md réconciliés avec l'état actuel.

## Limites et reprise
1. Revoir les fichiers 0.2 contre les prompts/cahiers de charge avant de les déclarer conformes.
2. Exécuter des validations SQL locales; aucune migration Supabase ne doit être appliquée sans accord explicite.
3. Concevoir RLS et matrice de permissions dans Prompt 0.3 après validation du 0.2.
4. Parser SMS et corpus de tests différés jusqu'à réception d'un corpus anonymisé réel.

## Passation
1. Fait : livrables initiaux du Prompt 0.2 déposés dans le dépôt.
2. Fichiers : trois migrations PostgreSQL, sync_queue SQLite, dictionnaire et conventions FR/EN; README/STATUS/CONTINUITY mis à jour.
3. Tables : organizations, profiles, organization_members, app_installations, audit_events, plans, subscriptions, payment_records, localized_content, sync_receipts, sync_queue.
4. Décisions : schéma multi-tenant et outbox idempotente proposés; SQL reste brouillon non appliqué.
5. Questions ouvertes : revue des besoins exacts des cahiers, contraintes de domaine, RLS, stratégie de conflits/synchronisation.
6. Prochaine étape : revue/correction et validation SQL locale du Prompt 0.2.
7. Approbations requises : toute application de migration Supabase, CI, déploiement, dépense.

Étape non terminée; attendre revue et accord avant de passer au Prompt 0.3.
