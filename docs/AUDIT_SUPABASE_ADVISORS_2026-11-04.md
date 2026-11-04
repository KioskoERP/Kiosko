# Audit des advisories Supabase — 4 novembre 2026

Projet Supabase observé : `fbdunsplvopdekniyfhx`  
Région : `eu-west-3`  
PostgreSQL : `17.11.0.011`  
Branche liée : `main` (branche par défaut unique retournée par l'API).

## Résultat synthétique des advisors

| Niveau | Contrôle | Nombre | Évaluation |
|---|---|---:|---|
| INFO | RLS activé sans policy | 29 tables | Contrôle manuel effectué : aucune permission directe anon/authenticated relevée sur les 29 |
| WARN | Fonctions SECURITY DEFINER exécutables par authenticated | 9 fonctions | Les corps ont été inspectés ; ils appellent `private.current_user_record_id()` et appliquent des contrôles de rôle/scope. À conserver dans la revue de sécurité, ne pas masquer le warning |
| INFO | Clés étrangères sans index couvrant | 90 | Optimisation à analyser par charge et cardinalité |
| INFO | Index inutilisés | 51 | Ne pas supprimer sur la seule base du faible trafic initial |
| WARN | Index dupliqué | 1 paire | Doublon exact confirmé sur `public.sync_receipts` |

Advisory documentation:
- RLS without policy: https://supabase.com/docs/guides/database/database-linter?lint=0008_rls_enabled_no_policy
- SECURITY DEFINER executable: https://supabase.com/docs/guides/database/database-linter?lint=0029_authenticated_security_definer_function_executable
- Unindexed foreign keys: https://supabase.com/docs/guides/database/database-linter?lint=0001_unindexed_foreign_keys
- Duplicate index: https://supabase.com/docs/guides/database/database-linter?lint=0009_duplicate_index

## 1. RLS enabled without policy — 29 tables

Un contrôle SQL en lecture seule de `pg_class`, `pg_policies` et `has_table_privilege` a confirmé les 29 lignes signalées.

Pour chacune :
- `relrowsecurity = true` ;
- zéro policy RLS ;
- aucun droit direct SELECT/INSERT/UPDATE/DELETE pour `anon` ;
- aucun droit direct SELECT/INSERT/UPDATE/DELETE pour `authenticated`.

Exemples sensibles vérifiés :
- `public.account_security` ;
- `public.kiosko_sms_duplicate_fraud_alerts` ;
- `public.sync_receipts` ;
- tables privées de codes promo/parrainage.

Pour ces tables, l'absence de policy est un verrouillage volontaire si les accès passent exclusivement par les fonctions serveur et `service_role`. **Ne pas ajouter de policy générique** pour faire disparaître le lint : cela pourrait exposer les données. Il faut maintenir l'absence de grants directs et tester chaque RPC privilégiée.

## 2. SECURITY DEFINER accessible à authenticated — 9 fonctions

Le warning de l'advisor concerne :
- `subscription_create_promo_code`
- `subscription_create_referral_code`
- `subscription_get_access_snapshot`
- `subscription_grant_provisional_access`
- `subscription_reserve_offer`
- `subscription_reserve_verified_offer`
- `subscription_review_payment_claim`
- `subscription_schedule_downgrade`
- `subscription_submit_payment_claim`

Les neuf corps ont été lus sur la base liée. Ils invoquent `private.current_user_record_id()` pour exiger une identité applicative active, puis appliquent des contrôles de rôle et/ou d'organisation/point de vente avant les changements ou lectures privilégiés. Les fonctions de réservation, de paiement et d'administration vérifient explicitement leurs rôles attendus. Le helper d'accès au snapshot vérifie l'appartenance active au périmètre de l'abonnement.

Le warning reste pertinent parce que chaque fonction est une surface RPC `public` `SECURITY DEFINER` callable par authenticated. La revue suivante doit :
1. vérifier un par un les contrôles de rôle, organisation, point de vente et état de session ;
2. confirmer qu'aucun paramètre ne permet de viser une organisation étrangère ;
3. vérifier que `search_path` est fixé (les neuf définitions observées utilisent un search_path vide) ;
4. confirmer avec tests positifs/négatifs le refus pour utilisateur sans rôle, rôle révoqué et terminal non enregistré.

Ne pas révoquer les droits en bloc sans analyser les parcours métier qui dépendent de ces RPC.

## 3. Unindexed foreign keys — 90

L'advisor remonte 90 FK sans index couvrant dans plusieurs sous-domaines (sync, abonnements, administration, référentiels, paiements, notifications). Ce sont des améliorations de performances, pas une raison d'ajouter des index sans mesure.

Ordre recommandé :
1. prioriser les tables écrites/consultées fréquemment ;
2. vérifier les plans `EXPLAIN (ANALYZE, BUFFERS)` sur requêtes représentatives ;
3. ajouter des index uniquement si la colonne FK est un filtre de jointure ou de suppression fréquent ;
4. inclure les index dans une migration testée sur PostgreSQL 17.

## 4. Duplicate index — sync_receipts

La duplication est confirmée par `pg_get_indexdef` :

- `sync_receipts_device_operation_unique`
- `sync_receipts_organization_id_device_id_client_mutation_id_key`

Les deux ont la même définition unique sur :
`(organization_id, device_id, client_mutation_id)`.

Le deuxième index est l'index d'une contrainte UNIQUE ; le premier est un index indépendant redondant. La correction envisagée est de supprimer uniquement `sync_receipts_device_operation_unique`, en conservant la contrainte UNIQUE et son index associé.

**Aucune suppression n'a été exécutée.** Le projet Supabase lié est la branche `main` par défaut, et les pushes GitHub peuvent y propager automatiquement les migrations. La suppression sera donc préparée avec migration et tests, puis traitée avec le niveau de précaution requis pour cette base.

## État d'exécution

- Audit réalisé en lecture seule via les advisors et requêtes SQL SELECT.
- Aucun grant, policy, fonction, contrainte, index, table ou migration n'a été modifié pendant cet audit.
- Le contrôle des 29 tables sans policies a confirmé le refus direct anon/authenticated sur toutes les lignes signalées.
- La paire d'index dupliquée est une redondance réelle.
- Les warnings SECURITY DEFINER sont des surfaces RPC à contrôler, mais les corps consultés comportent déjà des vérifications d'identité et de rôle/scope.
