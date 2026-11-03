# Kiosko — Continuité d'exécution

Mise à jour : 3 novembre 2026.

## Révision de référence

- Dépôt : `KioskoERP/Kiosko`.
- Branche : `main` uniquement.
- Dernier HEAD audité avant correction : `5c7c242158512f4e9c4c9c8ec03e825c207f7e1a`.
- Le lot de correction courant est intégré avec un message `[skip ci]` afin de ne pas lancer automatiquement les workflows ; les validations CI restent à exécuter après autorisation explicite.

## Résultats des actions GitHub auditées

- PostgreSQL 17, run `41610909761` : la stack démarre et toutes les migrations 0.2–0.11 sont rejouées sur une base locale propre. pgTAP s'arrête sur le contrat 0.2 (`table_name` ambigu) et le scénario 0.3 (5 lignes visibles au compte mère, attendu 2). Le lint n'a pas été atteint.
- Android, run `41610819244` : le script `core/shared/build.gradle.kts` échoue sur `java.security`, `java.net` et `readBytes`, avant la compilation des sept applications.
- Deno, run `41611082988` : 30 erreurs concentrées dans `supabase/functions/admin-console/index.ts`, provoquées par des objets JSON imbriqués non validés et un payload `unknown`.
- Anciennes erreurs Supabase de migration : `public.digest` corrigé vers `extensions.digest`, contrainte notification déjà existante gérée, index `apk_signing_keys` réécrit en index partiels compatibles avec PostgreSQL.

## Corrections intégrées dans le présent lot

- `supabase/tests/2026110113_prompt_02_schema_contract.sql` : alias `ic` et qualification des colonnes `information_schema.columns` pour éviter l'ambiguïté avec la variable PL/pgSQL.
- `supabase/tests/2026110113_prompt_03_rls_scenarios.sql` : garde sur `current_user` et `rolsuper/rolbypassrls`, puis journal des décisions de `can_access_transaction_scope` pour les deux points propres, un autre tenant, un abonnement expiré et un cas de grâce. La résolution du résultat 5 au lieu de 2 n'est pas déclarée tant que le test PostgreSQL n'a pas été réexécuté.
- `core/shared/build.gradle.kts` : imports explicites de `URL` et `MessageDigest`, lecture du flux par l'API Java 17 `readAllBytes()`.
- `supabase/functions/admin-console/index.ts` : type JSON récursif, validation d'objet JSON, rétrécissement de `promo`, `release`, `items`, `networks`, `parser_rules`, `settings` et `payload`. Les entrées invalides sont rejetées avant l'appel RPC/Edge.
- `README.md`, `STATUS.md`, `CONTINUITY.md` : résultats réels, anomalies et limites de vérification actualisés.

## Contrôles à exécuter après autorisation CI

1. Workflow PostgreSQL 17 : migration reset, pgTAP complet, puis lint. Vérifier les valeurs helper dans le message NOTICE du scénario RLS avant tout changement de politique.
2. Workflow Android : compilation debug/release des sept applications, tests JVM et vérification des APK ; la correction Gradle ne prouve pas encore la compilation métier.
3. Workflow Deno : `deno check` des 17 entrypoints et vérification qu'aucune erreur TypeScript ne subsiste dans la console admin.

## Limites et sécurité

- Aucun workflow n'a été relancé après ce lot ; les nouveaux résultats de test sont donc non vérifiés.
- Aucune migration n'a été appliquée sur Supabase distant ; la branche temporaire facturée (0,01344 USD/heure) requiert l'accord explicite déjà demandé dans la passation.
- Aucun APK signé avec le keystore de production, aucune publication et aucun déploiement.
