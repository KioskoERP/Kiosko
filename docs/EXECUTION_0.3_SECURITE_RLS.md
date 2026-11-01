# Exécution Prompt 0.3 — Sécurité des données et règles RLS

Date : 2 novembre 2026  
État : **TERMINÉ — MIGRATION ET LIVRABLES DE SÉCURITÉ PRÉPARÉS**  
Périmètre : fonctions helper, rôle/tenant/point, privilèges SQL, RLS, tolérance d'abonnement, écran de paiement, déclaration « J'ai payé », tests et passation.

## Résultat livré

Migration additive :
- `supabase/migrations/20261101130300_prompt_03_security_rls.sql`

Elle ajoute `client_outlets` et `payment_claims`, les colonnes de tolérance et de récupération de paiement, les fonctions d'autorisation, 35 policies RLS et les droits minimaux pour les tables gérées.

## Modèle de sécurité

- Authentification : `auth.uid()` et lien `users.auth_user_id` vers `auth.users`.
- Autorisations : affectations server-side dans `user_roles`, jamais claims issus des métadonnées utilisateur.
- Parent/owner/org_admin : tous les points de leur organisation.
- Manager : point explicitement assigné et équipe non privilégiée du même point.
- Operator : écriture dans le point assigné.
- Viewer : lecture seulement.
- Platform admin : abonnements et agrégats uniquement, aucune ligne transactionnelle.
- Sales rep/partner : aucun accès transactionnel, y compris en cas de rôle outlet additionnel.
- Abonnement hors tolérance : blocage des opérations métier; écran de paiement uniquement pour parent/administrateur d'organisation/gérant assigné.

## Fonctionnalité de récupération de paiement

Le RPC `public.acknowledge_payment(subscription_id)` est un wrapper `SECURITY INVOKER`. Il appelle `private.acknowledge_payment`, qui :
1. vérifie l'identité, l'annuaire utilisateur et le rôle autorisé;
2. confirme que l'abonnement existant appartient à la bonne portée/application et n'est pas annulé/suspendu;
3. crée ou met à jour un `payment_claims` ouvert;
4. enregistre la date et l'utilisateur de l'accusé sur l'abonnement;
5. écrit un événement d'audit minimal.

Ce bouton **ne crée pas de paiement et ne confirme pas le règlement**.

## RLS et privilèges

- 33 tables gérées avec RLS activée.
- 35 policies; les policies gérées héritées sont retirées avant remplacement.
- 27 fonctions privées SECURITY DEFINER avec `search_path = ''`.
- Deux wrappers RPC publics SECURITY INVOKER uniquement.
- Privilèges par défaut des futurs objets publics et privés fermés; GRANT explicites seulement.
- Les nouvelles fonctions et tables ne deviennent pas automatiquement exposées à la Data API. Les clients peuvent marquer une notification lue/traitée, mais ne modifient pas son statut d'envoi.

## Contrôles livrés

- Matrice de rôles et d'abonnements : **15/15 tests exécutés et réussis**.
- Contrôle statique de la migration : **16/16 vérifications au vert**.
- Ressources FR/EN : 56 clés dans chacune, avec parité complète.
- Tests PostgreSQL : huit scénarios prêts, fixtures créées dans une transaction et ROLLBACK final; script livré pour environnement local jetable.

## Fichiers livrés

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

## Clôture

**PROMPT 0.3 — LIVRABLES TERMINÉS.** La migration de sécurité, les helpers, politiques, droits, modèle de récupération, tests et passation sont déposés dans GitHub. La migration reste préparée et non appliquée au projet Supabase distant.
