# FICHIER DE PASSATION — Socle commun — Prompt 0.3 — 2026-11-02

## 1. Fait

- Sécurité RLS du socle commun préparée dans une migration additive.
- 33 tables gérées sous RLS avec 35 politiques.
- 27 fonctions privées SECURITY DEFINER avec search_path vide et droits EXECUTE limités.
- Deux wrappers RPC publics SECURITY INVOKER seulement.
- Compte mère/propriétaire/admin d'organisation : portée de toute son organisation.
- Gérant : point de vente assigné; données équipe du point uniquement et aucun autre propriétaire visible.
- Operator : écriture limitée à son point; viewer lecture seule.
- Administrateur plateforme : abonnements et métriques agrégées; pas de détails transactionnels.
- Commercial et partenaire : aucun accès aux transactions.
- Tolérance d'abonnement configurable par plan et par abonnement.
- Écran de récupération réservé au parent/administrateur d'organisation/gérant du point.
- « J'ai payé » enregistre un claim et un événement d'audit, jamais un paiement confirmé.
- Privilèges par défaut futurs fermés; GRANT explicites.
- Tests de matrice locale : 15/15 réussis.
- Revue statique de la migration : 16/16 contrôles au vert.
- Huit scénarios PostgreSQL avec fixtures et ROLLBACK livrés.

## 2. Fichiers créés ou modifiés

- `supabase/migrations/20261101130300_prompt_03_security_rls.sql`
- `supabase/tests/2026110113_prompt_03_rls_scenarios.sql`
- `local-schema/tests/test_prompt_03_policy_matrix.py`
- `local-schema/tests/test_prompt_03_rls_structure.py`
- `core/shared/src/main/res/values/strings.xml`
- `core/shared/src/main/res/values-en/strings.xml`
- `docs/localization-prompt-03.md`
- `docs/review-prompt-03.md`
- `docs/RESULTATS_TESTS_0.3.md`
- `docs/EXECUTION_0.3_SECURITE_RLS.md`
- `docs/PASSATION_0.3.md`
- `docs/EXECUTION_BASELINE.md`
- `docs/MATRICE_TRAÇABILITE_INITIALE.md`
- `README.md`, `STATUS.md`, `CONTINUITY.md`

## 3. Tables, fonctions et écrans

**Tables ajoutées :**
- `client_outlets` — attribution de clients à des points.
- `payment_claims` — déclaration de règlement à vérifier.

**Colonnes ajoutées :**
- `plans.grace_days`.
- `subscriptions.outlet_id`, `grace_days`, `payment_acknowledged_at`, `payment_acknowledged_by`.

**Helpers privés :** 27 fonctions, listées dans `docs/review-prompt-03.md`, avec search_path vide et EXECUTE limité.

**RPC :**
- `public.acknowledge_payment(uuid)` — SECURITY INVOKER vers une fonction privée d'écriture de claim/audit.
- `public.admin_subscription_summary()` — SECURITY INVOKER vers une fonction privée d'agrégation.

**Écran :** le contrat du bouton « J'ai payé » est préparé dans les ressources FR/EN et le RPC; le wiring UI sera intégré au lot de construction des écrans de paiement.

## 4. Décisions techniques

- Droits évalués à partir de auth.uid() et d'affectations server-side user_roles.
- Aucun claim JWT modifiable par l'utilisateur n'est utilisé pour les rôles.
- Les RLS héritées gérées sont supprimées avant d'ajouter les nouvelles policies.
- Helpers privés SECURITY DEFINER avec search_path vide; aucun SECURITY DEFINER dans public.
- Wrappers RPC publics invoker uniquement.
- Accès transactionnel exige rôle/portée exacte et abonnement actif dans la tolérance.
- Exception de paiement limitée à parent/owner/org_admin et manager assigné.
- La déclaration de paiement ne crée pas de paiement et ne confirme pas un règlement.
- Les futurs privilèges par défaut sont révoqués; tout nouvel accès nécessite un GRANT explicite.
- Les données administrateur sont exposées sous forme d'agrégats.

## 5. Tests et résultats

- 15 tests du modèle de droits exécutés localement : tous réussis.
- 16 contrôles statiques sur la migration actuelle : tous réussis.
- 56 clés FR et 56 clés EN; parité complète.
- Script PostgreSQL d'intégration livré avec huit scénarios et ROLLBACK. Le script est destiné à une base locale jetable; il n'a pas été exécuté contre le projet distant.

## 6. Prochain prompt recommandé

**Prompt 0.4 — Provisionnement administrateur et authentification.** Relier le flux de création contrôlé des utilisateurs Auth, `profiles`, `users`, `organization_members` et `user_roles`, interdire l'inscription libre, et préparer les tests d'accès.

## 7. Migrations et autorisations

La migration 0.3 est déposée dans GitHub mais **non appliquée** au projet Supabase distant. L'historique distant reste inchangé. Toute application de migration, autre mutation Supabase, CI, publication, déploiement ou dépense requiert une autorisation écrite spécifique.

**Étape terminée. J'attends ton accord avant de passer à la suivante.**
