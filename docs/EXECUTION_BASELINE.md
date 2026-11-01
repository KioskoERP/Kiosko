# Kiosko — État d'exécution unique

Mise à jour : 2 novembre 2026  
Référentiel normatif : prompts communs 00–07 et cahiers des charges 01–07.  
Journal de travail unique sur la branche main.

## Objectif
Construire et livrer les sept applications Android avec un noyau commun et un backend Supabase partagé, en conservant des artefacts et preuves vérifiables à chaque prompt.

## Règles actives
- Dépôt KioskoERP/Kiosko, branche main uniquement; aucune branche ni PR.
- Pas de CI, publication, déploiement, dépense ni mutation Supabase à distance sans accord écrit spécifique.
- Les migrations indiquées « préparées non appliquées » restent dans GitHub et ne modifient pas le schéma distant.
- Toute anomalie détectée devient une correction dans le périmètre autorisé; elle ne remplace pas l'exécution.
- Un contrôle de modèle/référence ne doit jamais être présenté comme un test d'intégration du moteur PostgreSQL.

## État d'architecture
- Modules actuels : :app (Kiosko), :core:shared et six modules :apps:*.
- Configuration Android présente : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26.
- Cadrage 0.1 : Kotlin natif/Compose, monorepo, sept applications, Room/WorkManager, distribution privée par APK; matrice de référence JDK 17 / Gradle 9.6.0 / AGP 9.5.0 / Kotlin 2.4.21 / SDK 36 / min SDK 26.

## Journal d'exécution
| ID | Action | État | Livrable |
|---|---|---|---|
| RESET-001 | Fixer prompts/cahiers comme sources normatives | Terminé | Ce journal |
| RESET-002 | Inventorier les prompts 00–07 et cahiers 01–07 | Terminé | docs/MATRICE_TRAÇABILITE_INITIALE.md |
| 0.1 | Choix de pile, monorepo, conventions, IDs, licences, versions et distribution | **Terminé** | docs/DECISIONS_TECHNIQUES_0.1.md |
| 0.1-HO | Passation du cadrage | **Terminé** | docs/PASSATION_0.1.md |
| 0.2 | Schéma partagé, migrations additives, sync_queue, dictionnaire, FR/EN et tests | **Terminé — migrations préparées non appliquées** | docs/EXECUTION_0.2_SCHEMA_DONNEES.md |
| 0.2-HO | Passation du schéma | **Terminé** | docs/PASSATION_0.2.md |
| 0.3 | Helpers d'autorisation, droits SQL minimaux, 33 tables RLS, 35 policies, tolérance et récupération paiement | **Terminé — migration préparée non appliquée** | docs/EXECUTION_0.3_SECURITE_RLS.md |
| 0.3-HO | Passation sécurité/RLS | **Terminé** | docs/PASSATION_0.3.md |
| 0.4 | Provisionnement administrateur, liaison Auth/profiles/users, aucun signup libre | Prochaine étape | — |

## État détaillé du Prompt 0.2
- Trois migrations additives : 20261101130000, 20261101130100, 20261101130200.
- 21 nouvelles tables et trois tables existantes étendues (organizations, plans, subscriptions).
- Dix tables historiques conservées.
- File locale SQLite/Room sync_queue, dictionnaire, textes et ressources FR/EN.
- Tests locaux 0.2 : 15/15 réussis; détails dans docs/RESULTATS_TESTS_0.2.md.
- Script de contrat PostgreSQL livré dans supabase/tests/2026110113_prompt_02_schema_contract.sql.
- Aucun changement de schéma ou de données appliqué au projet Supabase distant.

## État détaillé du Prompt 0.3
- Migration additive : supabase/migrations/20261101130300_prompt_03_security_rls.sql.
- 33 tables gérées avec RLS activée; 35 policies.
- 27 fonctions SECURITY DEFINER dans private avec search_path vide et privilèges EXECUTE limités; deux wrappers RPC publics SECURITY INVOKER seulement.
- Rôles parent/mère/admin d'organisation, manager, operator, viewer, platform_admin, sales_rep et partner.
- Helpers de scope tenant/point et d'abonnement; période de tolérance configurable par plan ou abonnement.
- Admin plateforme limité aux abonnements et agrégats; aucun détail transactionnel.
- Sales rep/partner exclus des transactions même en cas de rôle outlet additionnel.
- « J'ai payé » crée une déclaration payment_claims et un audit, jamais un paiement confirmé; accès limité au parent/org_admin ou manager affecté.
- Privilèges par défaut des futurs objets public/private fermés; GRANT explicites exigés.
- Matrice locale : 15/15 tests exécutés et réussis; résultats dans docs/RESULTATS_TESTS_0.3.md.
- Contrôles statiques du SQL committé : 16/16 au vert.
- Huit scénarios d'intégration PostgreSQL sont livrés avec fixtures et ROLLBACK dans supabase/tests/2026110113_prompt_03_rls_scenarios.sql; script non exécuté contre le projet distant.
- Aucune migration 0.3 appliquée au projet Supabase distant; historique distant inchangé.

## Prochaine action
Prompt 0.4 — provisionnement contrôlé des utilisateurs, liaison Auth / profiles / users / organization_members / user_roles et interdiction du libre-enregistrement. Les migrations 0.2 et 0.3 restent préparées jusqu'à autorisation écrite distincte.
