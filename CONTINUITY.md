# Kiosko — Continuité d'exécution

Mise à jour : 3 novembre 2026.

## Révision de référence et validations après correction

- Dépôt : `KioskoERP/Kiosko`.
- Branche : `main` uniquement.
- HEAD actuel : `e99a1c9cd6ae87230921e2cc7159b0bf7fbdc42a`.
- Lot de correction : `67fd01e19fedae78008f678d0273c23d15f23bf6`.
- [Deno run 41623043983](https://github.com/KioskoERP/Kiosko/actions/runs/41623043983) : **SUCCÈS**, Deno 2.9.8, les 17 entrées passées sans erreur.
- [Android run 41623039659](https://github.com/KioskoERP/Kiosko/actions/runs/41623039659) : **EN COURS** ; JDK17, SDK35, build-tools et Gradle8.13 configurés ; tâche de build des sept applications toujours active.
- [PostgreSQL run 41623050621](https://github.com/KioskoERP/Kiosko/actions/runs/41623050621) : **EN COURS** ; CLI installée, stack PostgreSQL locale éphémère en démarrage ; migrations, pgTAP et lint non terminés.
- La comparaison du HEAD actuel avec `67fd01e` ne montre que trois commentaires ajoutés dans les workflows. Les trois définitions complètes sont restaurées et l'arbre actuel contient 459 entrées.
- Les runs intermédiaires invalides sans jobs ne doivent pas être utilisés pour juger les corrections.

## Résultats des actions précédentes

- PostgreSQL 17, run `41610909761` : la stack démarrait et les migrations 0.2–0.11 étaient rejouées sur une base locale propre ; pgTAP échouait sur 0.2 (`table_name` ambigu) et 0.3 (5 lignes visibles au compte mère, attendu 2). Ce résultat doit être remplacé par le nouveau run encore actif.
- Android, run `41610819244` : le script `core/shared/build.gradle.kts` échouait sur `java.security`, `java.net` et `readBytes`, avant la compilation des sept applications.
- Deno, run `41611082988` : 30 erreurs concentrées dans `supabase/functions/admin-console/index.ts`.
- Anciennes erreurs Supabase de migration : `public.digest` corrigé vers `extensions.digest`, contrainte notification déjà existante gérée, index `apk_signing_keys` réécrit en index partiels compatibles avec PostgreSQL.

## Corrections intégrées dans le présent lot

- `supabase/tests/2026110113_prompt_02_schema_contract.sql` : alias `ic` et qualification des colonnes `information_schema.columns` pour éviter l'ambiguïté avec la variable PL/pgSQL.
- `supabase/tests/2026110113_prompt_03_rls_scenarios.sql` : garde sur `current_user` et `rolsuper/rolbypassrls`, puis journal des décisions de `can_access_transaction_scope` pour les deux points propres, un autre tenant, un abonnement expiré et un cas de grâce. La résolution du résultat 5 au lieu de 2 n'est pas déclarée tant que le test PostgreSQL n'a pas été réexécuté.
- `core/shared/build.gradle.kts` : imports explicites de `URL` et `MessageDigest`, lecture du flux par l'API Java 17 `readAllBytes()`.
- `supabase/functions/admin-console/index.ts` : type JSON récursif, validation d'objet JSON, rétrécissement de `promo`, `release`, `items`, `networks`, `parser_rules`, `settings` et `payload`. Les entrées invalides sont rejetées avant l'appel RPC/Edge.
- `README.md`, `STATUS.md`, `CONTINUITY.md` : résultats réels, anomalies et limites de vérification actualisés.

## Contrôles encore attendus des workflows actifs

1. Workflow PostgreSQL 17 actif : attendre migration reset, pgTAP complet, puis lint. Vérifier les valeurs helper dans le message NOTICE du scénario RLS avant tout changement de politique.
2. Workflow Android actif : confirmer compilation debug/release des sept applications, tests JVM et vérification de 14 APK ; la correction Gradle ne prouve pas encore la compilation métier.
3. Workflow Deno : terminé avec succès, 17/17 entrypoints vérifiés.

## Limites et sécurité

- Deno est vérifié vert ; Android et PostgreSQL sont encore actifs au dernier contrôle. Le statut global reste jaune.
- Aucune migration n'a été appliquée sur Supabase distant ; les migrations du workflow sont limitées à un PostgreSQL local éphémère. Toute branche temporaire facturée (0,01344 USD/heure) requiert un accord explicite.
- Aucun APK signé avec le keystore de production, aucune publication et aucun déploiement.
