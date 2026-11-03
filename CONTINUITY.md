# Kiosko — Continuité d'exécution

Mise à jour : 3 novembre 2026.

## Révision de référence et état des validations

- Dépôt : KioskoERP/Kiosko.
- Branche : main uniquement.
- Lot de correction initial : 67fd01e19fedae78008f678d0273c23d15f23bf6.
- [Deno run 41623043983](https://github.com/KioskoERP/Kiosko/actions/runs/41623043983) : SUCCÈS, 17/17 entrypoints.
- [PostgreSQL run 41623050621](https://github.com/KioskoERP/Kiosko/actions/runs/41623050621) : migrations 0.2–0.11 réussies ; pgTAP échoue sur le test des grants 0.2 et le contexte rôle du test 0.3 ; lint non atteint.
- [Android run 41623039659](https://github.com/KioskoERP/Kiosko/actions/runs/41623039659) : échec après analyse du build script sur le besoin compileSdk 36 d'AndroidX Core 1.17.0.
- Le lot courant met les tests SQL en cohérence avec les grants RLS explicites, rend le test 0.3 transactionnel et harmonise compileSdk 36 sur tous les modules Android. Aucun run post-correction encore disponible.
## Résultats des actions précédentes

- PostgreSQL 17, run `41610909761` : la stack démarrait et les migrations 0.2–0.11 étaient rejouées sur une base locale propre ; pgTAP échouait sur 0.2 (`table_name` ambigu) et 0.3 (5 lignes visibles au compte mère, attendu 2). Ce résultat doit être remplacé par le nouveau run encore actif.
- Android, run `41610819244` : le script `core/shared/build.gradle.kts` échouait sur `java.security`, `java.net` et `readBytes`, avant la compilation des sept applications.
- Deno, run `41611082988` : 30 erreurs concentrées dans `supabase/functions/admin-console/index.ts`.
- Anciennes erreurs Supabase de migration : `public.digest` corrigé vers `extensions.digest`, contrainte notification déjà existante gérée, index `apk_signing_keys` réécrit en index partiels compatibles avec PostgreSQL.

## Corrections intégrées dans le présent lot

- `supabase/tests/2026110113_prompt_02_schema_contract.sql` : qualification des colonnes `information_schema.columns`, allowlist des SELECT authentifiés correspondant aux tables protégées par RLS, plus assertions positives et négatives sur les privilèges.
- `supabase/tests/2026110113_prompt_03_rls_scenarios.sql` : transaction explicite pour que SET LOCAL ROLE authenticated et set_config(..., true) prennent effet ; les fixtures sont annulées par ROLLBACK après les assertions.
- `core/shared/build.gradle.kts` : imports explicites de URL et MessageDigest, lecture par readAllBytes ; compileSdk 36 dans ce module et les sept applications.
- `supabase/functions/admin-console/index.ts` : type JSON récursif, validation d'objet JSON, rétrécissement de `promo`, `release`, `items`, `networks`, `parser_rules`, `settings` et `payload`. Les entrées invalides sont rejetées avant l'appel RPC/Edge.
- `README.md`, `STATUS.md`, `CONTINUITY.md` : résultats réels, anomalies et limites de vérification actualisés.

## Contrôles à relancer après autorisation

1. Workflow PostgreSQL 17 : migration reset, pgTAP complet et lint. Confirmer les scénarios d'isolation sous authenticated et l'allowlist des grants sans extra grant.
2. Workflow Android : compiler les sept APK debug/release, exécuter les tests JVM et vérifier les 14 APK avec apksigner sous SDK 36.
3. Workflow Deno : déjà terminé avec succès, 17/17 entrypoints vérifiés.

## Limites et sécurité

- Deno est vert. Les runs Android et PostgreSQL ont échoué pour les causes décrites ; les correctifs sont poussés mais non retestés. Le statut global reste jaune.
- Aucune migration n'a été appliquée sur Supabase distant ; les migrations du workflow sont limitées à un PostgreSQL local éphémère. Toute branche temporaire facturée (0,01344 USD/heure) requiert un accord explicite.
- Aucun APK signé avec le keystore de production, aucune publication et aucun déploiement.
