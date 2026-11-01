# Revue technique — Prompt 0.3 — Sécurité des données et règles RLS

Date : 2 novembre 2026  
Source normative : Prompt 0.3 du prompt commun.  
Migration livrée : `supabase/migrations/20261101130300_prompt_03_security_rls.sql`.

## 1. Modèle d'autorisation

Les décisions d'accès reposent sur `auth.uid()`, l'annuaire `public.users` lié à `auth.users`, et les affectations attribuées côté serveur dans `public.user_roles`. Les métadonnées modifiables par l'utilisateur ne sont jamais une source d'autorisation.

- **Compte mère / propriétaire / administrateur d'organisation** : accès à tous les points de vente de sa propre organisation.
- **Gérant** : accès uniquement au point de vente attribué; lecture de l'équipe limitée aux utilisateurs affectés à ce même point; tout utilisateur portant un rôle propriétaire/compte mère/admin reste masqué au gérant, même s'il cumule aussi un rôle de gérant.
- **Opérateur** : lecture/écriture opérationnelle dans son point de vente attribué.
- **Consultation** : lecture uniquement sur son point de vente.
- **Administrateur plateforme** : consultation des abonnements et du RPC `admin_subscription_summary()`, qui retourne uniquement des agrégats (application, statut, volumes et montants rapprochés); aucune ligne de paiement ou transaction détaillée.
- **Commercial et partenaire** : exclusion explicite des helpers de lecture/écriture transactionnelle, même si une affectation de gérant leur est aussi attribuée.

Une FK composite organisation/point et les helpers vérifient le rattachement du point de vente au tenant demandé. L'énumération des points de vente est également liée à un abonnement actif.

## 2. Abonnements, tolérance et écran de paiement

- `plans.grace_days` fixe la tolérance par défaut; `subscriptions.grace_days` permet une tolérance propre à un abonnement. La valeur par défaut est zéro.
- Statuts `active` et `trialing` : accès si la date de fin n'est pas atteinte ou si la fin + tolérance reste valide.
- Statut `past_due` : accès uniquement jusqu'à `expires_at + grace_days`.
- Statuts `expired`, `cancelled`, `suspended`, dates de début futures, plan inactif ou enregistrement supprimé : pas d'accès opérationnel.
- Après la tolérance, les helpers transactionnels refusent lecture et écriture.
- L'exception de paiement est limitée au propriétaire, compte mère, administrateur d'organisation et gérant affecté au point; les opérateurs et profils lecture seule ne peuvent pas déclencher la récupération.
- L'écran de paiement n'est disponible que pour un abonnement existant de la bonne organisation/application/portée, non annulé ni suspendu.
- `public.acknowledge_payment(uuid)` est une façade `SECURITY INVOKER` vers `private.acknowledge_payment(uuid)`. Le traitement privé crée/met à jour une déclaration `payment_claims`, inscrit `payment_acknowledged_at/by` et une entrée d'audit. Il ne crée aucun paiement et ne confirme jamais un règlement.

## 3. Privilèges, RLS et fonctions

- RLS est activée sur les **33 tables** héritées et nouvelles gérées par cette migration.
- Les anciennes politiques gérées sont supprimées avant remplacement, pour éviter la combinaison OR des policies permissives.
- **35 policies** définissent les lectures et mutations autorisées.
- Les privilèges de table sont révoqués globalement sur les tables gérées, puis les opérations strictement nécessaires sont réattribuées.
- Les privilèges par défaut pour les futurs objets publics sont fermés aux rôles `anon` et `authenticated`; les futures fonctions ne gagnent pas automatiquement EXECUTE à PUBLIC.
- Les transitions de notification côté serveur restent protégées : le client ne peut modifier que read_at et action_done_at, jamais le statut d'envoi. Les tables sensibles sans accès client direct (payment_matches, referrals, partner_commissions, backups, sync_receipts et payment_claims) restent sans GRANT aux rôles anon/authenticated.
- Les **27 fonctions privées** privilégiées sont placées dans le schéma `private`, déclarées `SECURITY DEFINER`, et pinent `search_path = ''`. Leurs privilèges EXECUTE sont explicitement révoqués à PUBLIC/anon puis accordés à authenticated quand elles sont requises par les policies.
- Les deux fonctions RPC exposées en `public` (`acknowledge_payment` et `admin_subscription_summary`) sont `SECURITY INVOKER`; les traitements privilégiés se trouvent dans `private`.
- Les policies UPDATE comportent USING et WITH CHECK; les droits de table sont distincts des policies RLS.
- La disponibilité d'une table via la Data API reste distincte de ses privilèges et de RLS; les nouvelles tables ne sont pas exposées par simple supposition.

## 4. Tables et fonctions ajoutées par 0.3

Tables :
- `client_outlets` : affectation d'un client à un/des points de vente.
- `payment_claims` : déclaration « J'ai payé » en attente de vérification administrative.

Colonnes :
- `plans.grace_days` : délai de tolérance par défaut.
- `subscriptions.outlet_id`, `grace_days`, `payment_acknowledged_at`, `payment_acknowledged_by`.

Fonctions et RPC :
- `current_user_record_id`, `has_global_role`, `is_admin`, `has_org_role`, `has_outlet_role`, `is_org_member`.
- `can_read_org`, `can_read_outlet`, `can_write_outlet`, `outlet_ids`, `has_valid_subscription`, `has_valid_org_app`.
- `can_access_transaction_scope`, `can_write_transaction_scope`, `can_view_subscription`, `can_open_payment_screen`, `can_view_user`, `can_view_client`.
- `is_sales_or_partner`, `user_has_active_app`, `owns_device`, `can_read_payment`, `can_read_legacy_payment`, `can_read_audit_org`, `can_read_support_ticket`.
- Implémentations privées `private.acknowledge_payment` et `private.admin_subscription_summary`, avec wrappers publics SECURITY INVOKER.

## 5. Contrôles et tests

- Matrice de référence locale des rôles/points de vente/abonnements/tolérance : **15 tests exécutés, 15 réussis**.
- Contrôles structurels automatisés sur la migration courante : un seul BEGIN/COMMIT, fonctions privées toutes SECURITY DEFINER avec search_path vide, deux wrappers publics SECURITY INVOKER uniquement, 33 tables RLS, 35 policies, privilèges par défaut fermés et délimiteurs SQL équilibrés.
- FR/EN : 56 clés dans chaque ressource et ensembles de clés identiques.
- Suite SQL PostgreSQL locale : huit scénarios avec assertions explicites et ROLLBACK final; script livré dans `supabase/tests/2026110113_prompt_03_rls_scenarios.sql`.
- Le script SQL PostgreSQL est préparé pour une base locale jetable; il n'a pas été exécuté dans cette session. La base Supabase distante n'a pas été modifiée.

## 6. Compatibilité et suites

- La migration est additive après les migrations 0.2; les anciennes tables restent en place.
- Les rôles historiques `organization_members.role = owner/admin` sont pris en charge comme compatibilité, tandis que les nouveaux droits de point de vente utilisent `user_roles`.
- Les futures tables transactionnelles de Kiosko et des six produits doivent appeler `private.can_access_transaction_scope(org_id, app_code, outlet_id)` en USING et `private.can_write_transaction_scope(...)` en WITH CHECK.
- Le mapping Auth/provisionnement des utilisateurs et des rôles est réalisé au Prompt 0.4.
- La synchronisation serveur et ses endpoints restent à implémenter au Prompt 0.5.
