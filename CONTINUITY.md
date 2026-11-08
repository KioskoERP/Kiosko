# Kiosko — Continuité d'exécution

Mise à jour : 8 novembre 2026.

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


## Action du 4 novembre 2026 — doublons d'identifiants SMS Orange Money

- Branche maintenue : `main`. Révision de départ : `0b8edd5a1d346a0a4df65cdeb8e3e7d09aa4c284`.
- Ajout de `supabase/migrations/20261104100000_kiosko_sms_duplicate_fraud.sql` : identité canonique obligatoire pour `sms_transaction`, table serveur d'alertes de fraude, trigger de rejet sur conflit de clé de transaction.
- Mise à jour de `supabase/functions/sync-batch/index.ts` : normalisation opérateur/ID, clé `sms:<provider>:<transaction_id>`, immutabilité, résultat explicite `DUPLICATE_TRANSACTION_ID_FRAUD` et exclusion des soldes.
- Ajout des contrats SQL et Python sous `supabase/tests/` et `local-schema/tests/`.
- Documentation métier : `docs/KIOSKO_ORANGE_MONEY_SMS_ACCOUNTING.md`.
- **Tests non exécutés** : aucun Deno check, test Python, rejeu PostgreSQL ou workflow CI n'a été lancé. Le push est marqué `[skip ci]` selon les règles du dépôt.
- Le moteur de parsing SMS, le ledger OM/cash/commission et les vues UI restent hors de ce lot. Seul le garde-fou anti-doublon est intégré.

## Mise à jour d'audit — 4 novembre 2026 (révision b50e8f7)

Les informations historiques ci-dessus décrivent les résultats connus au moment de leur rédaction. Les trois validations CI ont ensuite été relancées avec succès sur le commit parent `0b8edd5a1d346a0a4df65cdeb8e3e7d09aa4c284` :
- PostgreSQL 17 / migrations / pgTAP / lint — run [41631473906](https://github.com/KioskoERP/Kiosko/actions/runs/41631473906) : **SUCCÈS**.
- Deno / 17 entrypoints Edge Functions — run [41631473855](https://github.com/KioskoERP/Kiosko/actions/runs/41631473855) : **SUCCÈS**.
- Android / sept applications / APK debug et release minifiés — run [41631473853](https://github.com/KioskoERP/Kiosko/actions/runs/41631473853) : **SUCCÈS**.

La tête actuelle `main` est `b50e8f788a925171e34585aff8d4dcb57ecc1e74` (`b50e8f7`), créée après ces runs avec le message `feat(kiosko): flag duplicate SMS transaction IDs as fraud [skip ci]`. Les validations ci-dessus prouvent donc le commit parent, pas le nouveau garde-fou anti-doublon. Aucun run Deno, PostgreSQL ou Android n'est associé à cette tête dans les vérifications observées. Le statut global du HEAD reste **JAUNE** jusqu'au test du garde-fou.

### Périmètre Kiosko restant

Le code actuel fournit le garde-fou serveur anti-doublon, mais pas encore le parseur SMS complet, le listener/importeur Android, la classification combinant numéro et nom du point de vente, l'historique sans impact comptable, la coupure et les soldes d'ouverture, le ledger OM/cash/commission, la recherche/reçus, ni l'onglet Profil. Ces éléments sont maintenant spécifiés dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`.

Aucun test n'a été lancé durant la mise à jour documentaire. Aucun déploiement, APK de production, changement Supabase distant ou publication n'a été effectué.


## Reprise de chantier — décisions métier intégrées au cahier des charges

- Additif créé : `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`.
- Spécification financière technique mise à jour : `docs/KIOSKO_ORANGE_MONEY_SMS_ACCOUNTING.md`.
- Invariants préservés : trois soldes séparés (OM, cash, commission) ; frais client hors comptabilité ; remontée commission comme transfert interne ; doublons exclus ; transaction source immuable.
- Démarrage comptable après import historique, soldes d'ouverture validés, rapprochement et coupure horodatée ; aucun historique n'est rejoué.
- Le code du garde-fou anti-doublon existe mais ses tests dédiés sont le premier contrôle à exécuter à la reprise.
- Prochaine tâche technique : exécuter les contrats Python et PostgreSQL/Deno ciblés pour le garde-fou, après autorisation CI si requise par les règles du dépôt ; puis construire le parsing et le ledger par tranches testées.
- PDF de base conservé inchangé ; l'additif est versionné dans son répertoire pour éviter une réécriture non contrôlée du document binaire.

## Correctif des tests anti-doublon — 4 novembre 2026

- Contrat pgTAP renforcé avec tests de comportement par insertions contrôlées : clé canonique, rejet de clé incohérente, déduplication par point de vente, isolation de deux points de vente, receipt fraud reject, retry idempotent, non-SMS non impacté et absence de données sensibles.
- Test Python dédié renforcé pour garder une trace des scénarios du contrat SQL.
- Aucun changement apporté au calcul comptable OM/cash/commission ; aucun changement sur les autres applications.
- **Tests non exécutés** : pas de PostgreSQL local disponible dans l'environnement courant, pas de CI lancée et aucune mutation Supabase distante.
- Reprise : exécuter le contrat sur PostgreSQL 17 local/CI, traiter toute erreur, puis confirmer Deno et les sept builds Android avant le statut vert.

## Source de vérité du retour anti-doublon — 4 novembre 2026

- Correction de l'Edge Function : le résultat de fraude est désormais lu depuis le reçu effectivement persisté dans `sync_receipts`, après exécution des triggers.
- RPC de lecture : `public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])`, `SECURITY INVOKER`, droits retirés à PUBLIC/anon/authenticated et accordés à service_role uniquement.
- Suppression de la déduction basée uniquement sur `SERVER_RECORD_WINS`, validation stricte de l'UUID d'opération SMS.
- Contrat pgTAP ajoute l'appel à la RPC et vérifie ses privilèges.
- Tests non exécutés ; aucune CI ni base distante touchée. Rejouer PostgreSQL/pgTAP et Deno avant toute déclaration verte.

## Ajustement du test des triggers partitionnés — 4 novembre 2026

Le pgTAP filtre maintenant les lignes `pg_trigger` par `tgrelid` parent. Les clones hérités des partitions ne faussent plus le compte attendu de deux triggers déclarés.


## Audit session sécurisée hors connexion — 4 novembre 2026

Référence détaillée : [docs/AUDIT_SESSION_SECURITE_OFFLINE_2026-11-04.md](docs/AUDIT_SESSION_SECURITE_OFFLINE_2026-11-04.md).

- Décision utilisateur confirmée : déverrouillage local hors ligne ; verrouillage toujours actif après inactivité, 30 minutes par défaut et délai configurable ; aucune option « Rester connecté ».
- Travail maintenu sur `main`.
- Les primitives PIN/biométrie et la file de synchronisation existent, mais ne sont pas intégrées au shell Android. Le client Auth Android et le fournisseur de jeton concret manquent dans le parcours inspecté.
- La base Room est créée sans chiffrement applicatif visible. Ce point bloque l'activation d'un stockage métier hors ligne déclaré chiffré.
- Le contrat `managed-login` demande actuellement organisation et point de vente avant connexion ; l'additif décrit une sélection du point de vente après connexion. Ce contrat doit être harmonisé avant le raccordement Android.
- Pas de timer/session lock intégré, pas de test spécifique de PIN/biométrie/inactivité, pas de recette appareil.
- La fonctionnalité reste **OUVERTE / NON VERTE**. Ne pas confondre primitives présentes et parcours livré.
- CI : Android/Deno/PostgreSQL verts sur `0b8edd5a`, avant les derniers commits anti-doublon SMS ; aucun run GitHub Actions n'est associé au HEAD `ac5d90f` audité. Aucun changement Supabase distant.


## Vérification de la liaison Supabase — 4 novembre 2026

Une lecture du projet Supabase lié au dépôt a confirmé :
- projet `fbdunsplvopdekniyfhx`, état `ACTIVE_HEALTHY`, Postgres 17 ; une seule branche Supabase apparaît, `main`, marquée `is_default=true` ; aucun projet de preview séparé n'a été retourné ;
- migration distante `20261104132000_kiosko_login_outlet_selection` présente dans l'historique de migrations ;
- Edge Function `managed-login` active, `verify_jwt=false`, et `complete-first-password-change` active, `verify_jwt=true`.

Ces états distants sont apparus après les commits GitHub via l'intégration GitHub–Supabase du dépôt. Aucun appel manuel à `apply_migration` ou `deploy_edge_function` n'a été effectué pendant cette session. Cela montre néanmoins que les pushes sur `main` peuvent avoir des effets sur le projet Supabase lié : avant d'ajouter d'autres migrations ou changements Edge, vérifier et traiter ce projet comme l'environnement principal relié au dépôt, pas comme une base de test isolée.

La présence des migrations et fonctions ne constitue pas une recette fonctionnelle : le login réel, la sélection par un utilisateur réel, le changement de mot de passe provisoire, l'enregistrement d'appareil et les refus RLS n'ont pas encore été testés sur ce projet.


## Audit des advisors Supabase — 4 novembre 2026

Rapport : [docs/AUDIT_SUPABASE_ADVISORS_2026-11-04.md](docs/AUDIT_SUPABASE_ADVISORS_2026-11-04.md).

- 29 tables RLS sans policy signalées INFO. Contrôle SQL direct : pour les 29, aucun droit direct anon/authenticated SELECT/INSERT/UPDATE/DELETE ; le verrouillage sans policy est donc volontaire à ce stade et ne doit pas être remplacé par une policy générique.
- 9 fonctions publiques SECURITY DEFINER signalées WARN. Les corps consultés vérifient l'identité via `private.current_user_record_id()` et les rôles/scope ; elles restent à valider par des tests négatifs dédiés, sans masquer le warning.
- 90 FK sans index couvrant : chantier performance à prioriser selon plans d'exécution réels.
- 51 index signalés inutilisés : pas de suppression sans observation d'une charge réelle.
- 1 doublon exact confirmé sur `public.sync_receipts` : `sync_receipts_device_operation_unique` est redondant avec l'index de la contrainte UNIQUE `sync_receipts_organization_id_device_id_client_mutation_id_key`. Aucune suppression exécutée.
- Audit en lecture seule ; aucune politique, permission, fonction, index ou contrainte distante modifiée.


## Correctifs d'authentification — 4 novembre 2026, 13:46 UTC

- `managed-login` : regex E.164 corrigée (un seul antislash devant le +) ; validation du jeton par `auth.getUser(access_token)` explicite.
- `complete-first-password-change` : validation explicite du JWT ; vérification que `must_change_password=true` ; mise à jour du mot de passe uniquement pour l'utilisateur issu du JWT validé via `admin.updateUserById` ; finalisation du verrou par le RPC serveur. Aucun identifiant utilisateur issu du corps de requête n'est utilisé.
- Deno 17 entrypoints : PASS sur le commit `e150d7cb9487a6ea744b8d1fa3f7687f7a7978c1`, run [41840778431](https://github.com/KioskoERP/Kiosko/actions/runs/41840778431).
- Supabase lié : versions 2 des fonctions `managed-login` et `complete-first-password-change` observées après propagation GitHub–Supabase. La première expose la regex E.164 corrigée et l'appel getUser avec JWT explicite ; la deuxième valide le JWT, le verrou provisoire et l'identité avant la mise à jour du mot de passe.
- PostgreSQL run [41840778442](https://github.com/KioskoERP/Kiosko/actions/runs/41840778442) : en attente/exécution ; aucun résultat final revendiqué à l'instant de cette note.
- Android run [41838039064](https://github.com/KioskoERP/Kiosko/actions/runs/41838039064) : toujours bloqué à l'étape Gradle (run started 13:26 UTC, dernier updated_at observé 13:27 UTC), aucun verdict ni journal final récupérable. Ne pas déclarer le build vert.
- Le changement de mot de passe provisoire a nécessité une correction du contrat Edge : `updateUser()` ne doit pas dépendre d'une session implicite non persistée. La fonction serveur utilise désormais l'identité du JWT contrôlé, jamais un user_id fourni par le client.

## Correction du verrouillage de session — 4 novembre 2026

HEAD de reprise après corrections : `50e0873098206642541044eb9e97229fd8be831a` (`main`).

Actions réellement commitées :
1. `b1801f255c53da90cfea99b9aa1f3d9719a69b2b` — horodatage monotone + contrôle `BOOT_COUNT`, refus si métadonnées absentes ou incohérentes.
2. `b46027648f6c128205fdccf6f72a29f2fe385e31` — gate Android : contrôle et avertissement d'inactivité basés sur `elapsedRealtime`.
3. `98a5aac7765933a53c87bd21e59f027489d417e8` — dépendance JUnit pour tests JVM.
4. `50e0873098206642541044eb9e97229fd8be831a` — quatre tests de validation de l'horloge de session.

Les valeurs historiques enregistrées avec `currentTimeMillis` ne sont jamais interprétées comme des valeurs `elapsedRealtime`. Au prochain accès, elles ne valident donc pas la session ; le PIN local ou une nouvelle authentification rétablit un nouveau marqueur fiable.

Vérification effectuée : les quatre écritures GitHub ont retourné des SHA de commit ; la lecture des fichiers modifiés est la prochaine vérification requise. Tests Gradle/JUnit et build Android **non exécutés**. Aucun workflow CI, déploiement, APK de production ou appel de mutation Supabase n'a été déclenché.

Prochaine correction prioritaire : livrer le contrat complet d'import SMS (classification historique/non comptabilisante versus transaction après activation), puis son parseur testable avec les fixtures exactes des messages point de vente. Enchaîner ensuite sur le ledger séparant OM, cash et commission, sans réutiliser les frais client dans les soldes.

## Lot de corrections Kiosko — session, identité SMS et règles comptables

Date : 4 novembre 2026. Branche : `main`. Tous les commits ont été poussés avec `[skip ci]`, sans déclencher de workflows.

### Réalisé

- Verrou de session monotone + BOOT_COUNT : `b1801f2`, intégration dans `KioskoAuthenticationGate` : `b460276`, JUnit : `98a5aac` et `50e0873`.
- Moteur pur de comptabilité : `45d3409`, exigence explicite de la liste des IDs sources déjà postés : `cd0af67`; tests : `a3b765a`, `f8db664`.
- Comparateur d'identité point de vente : numéro + nom, avec normalisation Cameroun : `2c6297f`, `7aa9bfa`; tests : `b21dd1d`.
- Parser strict du gabarit OrangeMoney fourni : `d8f9011`, rejet montant nul : `c9bca4c`; tests : `d1d0fb7`, `6f6d6f6`.
- Documentation README et statut mise à jour : commits `278a6d8` et `48f2223`.

### Limites à respecter

Ces briques sont des fonctions métier pures et des tests source ; elles ne sont pas encore intégrées dans un parcours applicatif complet. Il manque encore le BroadcastReceiver et l'import historique après consentement SMS, les entités/DAO Room, la transaction DB atomique qui insère source + mouvements, l'outbox idempotente, les fixtures de tous les vrais formats, les règles de rôle expéditeur/bénéficiaire, les soldes d'ouverture/coupure/clôture, la recherche/reçu et les écrans.

Le parser actuel ne valide qu'un gabarit fourni ; aucune affirmation de couverture complète Orange Money. L'identité matcher dit où le point de vente apparaît, mais la qualification métier dépôt/retrait doit aussi être vérifiée avec le sens opérationnel réel avant le mapping vers le ledger. Pas de permission SMS ajoutée au manifeste et aucune permission demandée dans l'application : l'assistant de consentement doit exister avant cela.

### Vérifications

- Les fichiers et SHA de commit ont été relus via GitHub après écriture.
- 27 tests JUnit ajoutés, **non exécutés**.
- Aucun Gradle test, Android build, CI, migration, déploiement ou release n'a été exécuté.
- Aucun changement Supabase n'a été poussé dans ce lot ; il n'y a donc pas de migration métier susceptible d'être auto-appliquée au projet relié.

### Reprise exacte

HEAD de code observé avant la dernière mise à jour documentaire : `6f6d6f64d9acd133da756729015f1d0ae2c7d749`. Dernier commit documentaire ensuite : `48f2223784f7baf14eff56f735a95da716a20da4`.

Prochaine étape de construction : établir un modèle local de transaction immuable et son DAO Room ; concevoir une transaction atomique qui persiste l'événement SMS, les trois mouvements éventuels et l'état d'idempotence ensemble. Avant tout mapping automatique, ajouter des fixtures exactes par format/rôle, et faire valider le sens opérationnel de chaque template. Puis intégrer l'assistant de consentement, l'import historique, le listener, et seulement ensuite déclarer les permissions Android.

## Résolveur directionnel SMS ajouté

- `KioskoOrangeMoneyClassificationResolver.kt` ajouté au commit `32de0f55f4137f8ca4a118ffc4d7037e502e5c36`.
- Tests associés ajoutés au commit `7aabd5012fdee9b224329b99e6ba722f56b25695`.
- Règle appliquée : le dépôt exige que le point de vente soit l'émetteur ; le retrait exige qu'il soit le bénéficiaire ; le transfert suit le rôle. Toute contradiction ou identité ambigüe est mise en revue. Les statuts d'échec/annulation/attente restent non comptabilisables.
- Nombre total de tests JUnit écrits dans ce lot : 34 (session 4, ledger 8, identité 7, parser 8, classification 7). Ils ne sont pas exécutés.
- Le résolveur prépare le passage au moteur, mais aucune écriture n'est encore persistée dans Room et aucune outbox métier n'est créée pour ces opérations.

## Étape suivante exécutée : raccordement du flux SMS et comptabilité locale

Date : 5 novembre 2026. Travail sur `main`, commits `[skip ci]`. Dernier HEAD de code avant l'ajout de cette note : `588a342864988b04b35ee488e1c585293416b5ab`.

### Changements principaux

- **Room / migrations** : `KioskoAccountingEntities.kt`, `KioskoAccountingDao.kt`, `SyncDatabase.kt`; base portée à la version 7. Migrations 4→5 (outlet settings, ouverture comptable, SMS, ledger), 5→6 (`sync_enqueued` avec default SQL/Room aligné), 6→7 (fin import).
- **Repository** : `KioskoSmsAccountingRepository.kt` configure et verrouille l'identité, importe l'historique, capte le direct, classe, calcule les écritures, sauvegarde source/ledger/outbox atomiquement et expose soldes, listing et recherche par numéro.
- **Dédoublonnage appareil** : `KioskoSmsEventIdentity.kt` et tests. Identifiant scoped org/outlet/device ; quand la ligne Android est connue, import historique et réception directe convergent sur le même identifiant. Le serveur reste l'arbitre des doublons transactionnels entre appareils.
- **Receiver** : `KioskoSmsBroadcastReceiver.kt`, récepteur SMS avec ID de ligne Android recherché après délai court, session chiffrée, aucun log de corps SMS.
- **Manifest** : permissions `READ_SMS`/`RECEIVE_SMS` et receiver uniquement dans `app/src/main/AndroidManifest.xml` de Kiosko.
- **Interface** : `KioskoSmsAccountingSetupSection.kt` intégré au shell Kiosko dans `ProductAppRoot.kt` : consentement, import, soldes d'ouverture, recherche et partage reçu PDF.
- **Sécurité** : révocation du consentement stockée à 0, vérifiée à l'intérieur des transactions de capture/import ; réautorisation possible ; l'import complémentaire rattrape les messages manqués pour les rôles de gestion ; l'ouverture comptable relit et revalide consentement/perms dans la transaction Room ; gestionnaires seulement pour configurer/importer/ouvrir.

### Commits code de cette étape (SHA courts)

- `3ea43e6` entités Room ; `434ad85` DAO ; `51c85e5`, `b0a2c81`, `7e45f1c` migrations.
- `557c7e7` repository initial ; `03f9af9`, `6cd0701`, `2d55de0`, `8178ab5`, `4f59ba9` corrections import/doublon/outbox/coupure.
- `1c9e3df` receiver ; `680bedf` manifest.
- `ffdb82d` UI ; `987e94c` shell ; `dd1841b` recherche/reçu.
- `8639b20` alignement du default Room ; `2b2ec05`, `950ec2c`, `c8b811f`, `35fea8b`, `92496f1`, `af58b6c`, `2f777e6`, `f3a8da8`, `031deef` identité d'événement et tests.
- `7e82760` rôles de gestion ; `6489152`, `6f37fc3`, `0d19862`, `eedc89e`, `e2b68b0`, `61ca9b6`, `a0b752a`, `b92d553`, `73445c7`, `588a342` consentement, revalidation et correctifs transactionnels/import.

### Validation

- 40 tests JUnit sources présents, **0 exécuté** (session 4, ledger 8, matcher 7, parser 8, classification 7, identité d'événement 6).
- Aucun build Android/Gradle/Room migration test ni GitHub Actions exécuté. Les commits ont `[skip ci]`.
- Aucun changement Supabase distant, migration de production, APK publié ou déploiement.
- Lecture de fichiers GitHub après chaque écriture effectuée ; cela vérifie la présence du code, pas sa compilation.

### Écarts encore bloquants

- Parser limité au gabarit confirmé ; date transactionnelle actuellement dérivée de la réception/import.
- Clôture journalière automatique, gestion d'ajustements tardifs avec justificatifs et rapports mensuels pas encore implémentés.
- Hiérarchie parent/enfant et administration centrale des SIM manquantes.
- Le ledger reste sur l'appareil et inclus dans l'enveloppe générique ; pas de table agrégée métier côté Supabase ni de sync descendante multi-appareils.
- PDF reçu partageable mais non signé cryptographiquement.
- Permissions Android SMS restreintes : une autorisation par l'installateur peut être nécessaire, l'invite de runtime n'étant pas une garantie.
- Validation des migrations Room et receiver sur appareils réels absente.

### Reprise exacte

HEAD de code avant l'écriture du présent document : `588a342864988b04b35ee488e1c585293416b5ab`. Lire ensuite le HEAD courant, puis autoriser explicitement Android/PostgreSQL/Deno CI. Corriger les erreurs sur ce SHA exact et refaire une recette appareil avant toute déclaration verte. Le vert d'implémentation métier nécessitera ensuite les clôtures, ajustements, hiérarchie, ledger serveur et formats SMS supplémentaires.


## Correctif de commission sur les transferts — 5 novembre 2026

- Révisions de départ du correctif : changements successifs sur `main` après le HEAD `bdf1641`.
- `KioskoOrangeMoneyClassificationResolver` supprime toute commission sur les transferts sortants et entrants génériques.
- `KioskoAccountingEngine` rejette une commission positive sur `TRANSFER_SENT` / `TRANSFER_RECEIVED` avec `INVALID_COMMISSION`, sans écrire de mouvement.
- Tests mis à jour : `KioskoAccountingEngineTest` et `KioskoOrangeMoneyClassificationResolverTest` ; total source actuel : 42 tests JUnit. Non exécutés à cette étape.
- Justification : le code ne possède pas encore de référentiel vérifiable des comptes commerciaux des autres points de vente. En attendant, ne pas créditer de commission sur un transfert évite une comptabilisation spéculative.
- Auto-déploiement Vercel désactivé temporairement par `vercel.json` (`git.deploymentEnabled=false`) ; aucune pause du site et aucun nouveau déploiement demandés.
- Les validations Android, PostgreSQL 17 et Deno doivent être déclenchées depuis le même HEAD final après intégration de la correction.

## Prompt 1.1 — correction OTP/PIN et nouveau solde — 5 novembre 2026

### Base et portée
- Branche : main. HEAD de départ : ac0d9c6805a4b16e6b57479d240986033fae3b13.
- Aucun changement au classificateur directionnel déjà validé : numéro + nom du point de vente concordants ; dépôt si point de vente émetteur ; retrait s'il est bénéficiaire ; transfert générique suivant le rôle.

### Modifications poussées
- KioskoOrangeMoneySmsParser.kt : ignore explicitement OTP/PIN et code personnel de vérification avant toute extraction transactionnelle ; ajoute le parsing exact du champ Nouveau Solde en texte décimal.
- KioskoAccountingEntities.kt : nouveau champ nullable balance_after_xaf.
- SyncDatabase.kt : Room 7→8, migration additive MIGRATION_7_8 enregistrée.
- KioskoSmsAccountingRepository.kt : persistance structurée, reconstruction du parseur et payload sync du nouveau solde ; version de parseur 2.
- KioskoSmsAccountingSetupSection.kt : affichage du nouveau solde sur le reçu.
- KioskoOrangeMoneySmsParserTest.kt : trois tests source supplémentaires.
- Kiosko Orange Money docs, README, STATUS, CONTINUITY, matrice et fiche de passation Prompt 1.1 mis à jour.

### Contrôle effectué
- Compilation et exécution d'un harnais Kotlin local avec kotlinc : PASS pour le modèle réel confirmé, solde 1105.75, détection OTP/PIN, solde mal formé et sender non exact.
- Tests JUnit/Gradle : non exécutés. Build Android et migration Room sur appareil : non exécutés.
- Aucune CI/GitHub Actions, aucun appel de mutation Supabase, aucun déploiement, aucune APK et aucune PR/branche.

### Écarts encore ouverts
- Les variantes non couvertes par la fixture restent à vérifier ; ne pas prétendre que CI/CO/PP/MP sont toutes validées par des exemples réels distincts.
- L'horodatage métier est encore le timestamp Android de réception/import.
- Clôtures/ajustements tardifs, hiérarchie parent/enfant, ledger serveur et synchronisation descendante, signature cryptographique des reçus restent à construire.
- Statut : JAUNE, pas vert.


## Reprise — audit multi-services SMS et couche IA — 5 novembre 2026

### Fait sur `main`
- Catalogue multi-services ajouté/étendu dans `core/shared/src/main/java/com/naxa/core/sms/KioskoSmsServiceCatalog.kt`.
- Parseur du paiement marchand MTN AXX ajouté dans `KioskoMtnMobileMoneySmsParser.kt`; la fixture réelle fournie est couverte par un test source.
- Routage local-first et anonymisation: `KioskoSmsAiRoutingPolicy.kt`.
- Client Android pour classification et lecture des règles actives: `KioskoSmsIntelligenceApiClient.kt`.
- Récepteur et import historique élargis aux candidats multi-services: `KioskoSmsBroadcastReceiver.kt`, `KioskoSmsAccountingRepository.kt`.
- Passerelle Gemini/Groq/OpenRouter préparée: `supabase/functions/sms-intelligence/index.ts`; JWT activé dans `supabase/config.toml`.
- Audit de couverture créé: `docs/KIOSKO_SMS_SERVICES_AUDIT.md`; README et STATUS actualisés.

### Services couverts par le catalogue
Orange Money, MTN MoMo/MobileMoney, Wave, Camtel, crédit/eRecharge, forfaits Internet Orange/MTN, Nexttel, Yoomee, ENEO, Camwater, Canal+, StarTimes, DStv, Express Union, Western Union, MoneyGram, frais scolaires, concours/examens, transport, assurances, paiements internationaux, taxes/administratif et Autre service.
Les expéditeurs stricts confirmés restent uniquement `OrangeMoney` et `MobileMoney`.

### Limites bloquantes à traiter dans les prochains lots
1. Parseurs réels dédiés manquants pour la plupart des services; pas d'expéditeurs officiels inventés.
2. Ledger actuel limité OM/cash/commission; ajouter floats par réseau, stock de crédit/eRecharge, stock SIM et avoirs/solde par service avant tout post financier MTN/utilitaire/multiservice.
3. Le paiement marchand MTN AXX (2 550 XAF; ID 19112393907) est parsé et identifié par nom + numéro, mais reste en revue; le solde 43 XAF du payeur n'est pas un solde AXX.
4. Les candidats génériques sans ID transaction fiable sont enregistrés en revue locale mais ne disposent pas encore d'un type de sync serveur approprié.
5. La passerelle IA et le client Android sont préparés, mais l'appel n'est pas encore branché au flux de réception/import; les clés ne sont pas configurées et la fonction n'est pas déployée.
6. La lecture des règles partagées depuis `parser_rules` est préparée; la publication des propositions, les tests de régression, leur promotion et un interpréteur local de règles apprises restent à réaliser.
7. Les tests de catalogue et du parseur MTN sont ajoutés mais non exécutés; aucun build Android, Deno, PostgreSQL ou test appareil n'a été lancé.

### HEAD et garde-fous
- Code avant actualisation documentaire: `9272a761cf3e7b508ab4a64ec59dc25c074cca03`.
- Commit README: `a692ce0c98d5673fd38e650d64d21161b067ad47`.
- Commit STATUS: `1a46361e1b64468648910540a394d3ef031a1f43`.
- Le commit de la présente fiche sera le HEAD de reprise à relire avant la prochaine intervention.
- Aucun workflow CI, aucun déploiement, aucune APK, aucune migration Supabase distante, aucun secret fournisseur et aucun appel IA payant n'ont été exécutés.

### Prochaine étape recommandée
Prompt 1.3 — compléter le moteur de soldes multi-réseaux et stocks (floats par réseau, stock de crédit par opérateur, stock SIM, avoirs propres aux services), avec opérations/effets équilibrés et tests locaux des mouvements. Avant de poster MTN, Wave ou services utilitaires, modéliser les comptes correspondants et les contreparties.

**Statut global: JAUNE; aucune couverture multi-services complète n'est revendiquée.**


### Complément — candidats de règles IA partagés — 5 novembre 2026
- `supabase/functions/sms-intelligence/index.ts` vérifie maintenant l'accès actif à l'application Kiosko avant les appels modèle et la proposition de règles.
- Une proposition structurée avec confiance ≥ 0,90 et au moins deux marqueurs est enregistrée sans SMS brut dans `public.parser_rules` en `enabled=false`, avec empreinte de déduplication. Le candidat est visible dans le back-office/base mais pas distribué comme règle active.
- `KioskoSmsIntelligenceApiClient.kt` expose les états de candidat et la lecture des règles actives par PostgREST.
- Test ciblé local du parseur MTN AXX avec kotlinc : **PASS** (ID, montant, nom légal, numéro, date, solde portefeuille payeur distinct et rapprochement AXX). Les JUnit, build Android, Deno et tests PostgreSQL restent non exécutés.
- HEAD code avant mises à jour documentaires de ce complément : `87d8a9fdbf1049bf64230d9ff714b7497374caca`. HEAD de reprise courant à relire après les deux commits documentaires suivants.

### Reprise — Prompt 1.2 / contrôles comptables et file de revue — 7 novembre 2026

- HEAD vérifié : `6f5b3d5220a21614173f8b50bfa6710ef7840a1d`.
- La requête Room d'activation inclut les SMS sans ID fournisseur. La politique de coupure classe l'historique sans ID comme historique et les messages courants incomplets comme `NEEDS_REVIEW`; les dates invalides restent en revue.
- Le ledger OM rejette une commission qui dépasse le montant de transaction. L'API du moteur reste dépourvue de frais client, qui sont seulement informatifs.
- File de revue ajoutée au DAO/repository et à l'interface. Statuts suivis : attente activation/classification, revue, échec, annulation et doublon. Un bouton d'actualisation est toujours visible, même quand la file est vide.
- Redaction IA renforcée : marqueur explicite de données secrètes; la route devient `RequiresManualReview` pour OTP/PIN/code secret. Pas d'appel IA ni de transfert fournisseur.
- Le résultat d'intake `IGNORED_NON_ORANGEMONEY` a été remplacé par `IGNORED_NON_SERVICE` pour refléter les familles multi-services.
- Harnais Kotlin/JVM ciblé : 12 assertions PASS. Vérification des contrats sources par lecture GitHub : 11 invariants PASS. Cela n'équivaut pas à Gradle/JUnit ou à une exécution Room.
- Test Python de contrat ajouté : `local-schema/tests/test_kiosko_prompt12_accounting_review.py`.

**Limites pour clôturer Prompt 1.2 :** la suite JUnit/Gradle et la compilation Android ne sont pas exécutées (pas de `gradlew`, pas de Gradle disponible); tests Python/Deno/PostgreSQL et recette appareil non exécutés. Le moteur multi-services n'est pas branché au repository Room; les SMS sans ID restent locaux et non synchronisés. Statut JAUNE.

### Correctif critique MTN AXX — 7 novembre 2026

- HEAD contrôlé : `e8bdca7759adbf08852536b71dcaa1886e6710f3`.
- Le finaliseur de messages différencie maintenant `mtn_mobile_money` avant d'exécuter `parsedFrom()` OrangeMoney. Cela évite de passer `MERCHANT_PAYMENT` dans un enum OrangeMoney limité à Dépôt/Retrait/Transfert.
- `KioskoMtnFinalizationPolicy` maintient le paiement marchand confirmé en revue tant que le float MTN n'est pas raccordé; l'identité inconnue/ambiguë est aussi en revue; les statuts non confirmés restent FAILED/PENDING/CANCELLED et ne créent pas d'écriture.
- Tests JUnit ajoutés dans `KioskoMtnFinalizationPolicyTest`; le contrat statique `test_kiosko_prompt12_accounting_review.py` vérifie la branche MTN.
- Harnais Kotlin/JVM ciblé : **15 assertions PASS**; vérification des sources du dépôt : **12/12 PASS**.
- Cette correction sécurise la file et l'activation, mais le crédit du float MTN n'est pas encore comptabilisé dans Room. Le moteur multi-services existe mais reste non intégré à ce repository.

**Prompt 1.2 demeure JAUNE** tant que JUnit/Gradle, build Android/Room, tests de base jetable et recette appareil ne sont pas exécutés.


## Reprise — campagne de validation Prompt 00 — 8 novembre 2026

HEAD de reprise : `6898d6c1fb5a58ba471e5d6335188535ecdaa670` sur `main`.

- [Rapport de campagne](docs/VALIDATION_PROMPT_00_2026-11-08.md).
- Python contracts : 271/271 PASS ; contrats obsolètes Prompt 06/07/15 et ledger des migrations corrigés.
- [Deno run 42489800141](https://github.com/KioskoERP/Kiosko/actions/runs/42489800141) : PASS, 19 entrypoints.
- [Admin browser E2E run 42489868405](https://github.com/KioskoERP/Kiosko/actions/runs/42489868405) : PASS, backend simulé.
- [Android run 42489800194](https://github.com/KioskoERP/Kiosko/actions/runs/42489800194) : en cours au dernier contrôle ; corrige le doublon `normalizedBody` révélé par le run initial.
- [PostgreSQL run 42490187970](https://github.com/KioskoERP/Kiosko/actions/runs/42490187970) : en cours sur environnement local jetable, après correction du corps PL/pgSQL dans la migration de déduplication multi-appareil.
- Le premier replay PostgreSQL a appliqué les migrations précédentes et a isolé une erreur syntaxique dans `20261107180000_kiosko_same_sms_event_cross_device_dedupe.sql`; correction poussée dans `6898d6c1`.
- Un workflow Playwright séparé exécute désormais le parcours admin. Il ne représente ni une preuve Supabase Auth/MFA réelle ni une recette Android physique.

**Statut global : JAUNE.** Ne pas clôturer la validation sans le résultat final Android et PostgreSQL/pgTAP/lint. Aucun déploiement, APK publié ni migration de production effectué.


### Résultats confirmés de la campagne — 8 novembre 2026

- HEAD source de la relance Android : `74fa4754c68f8d5b65374ccc05b236ceb2e0d70f`.
- [PostgreSQL 17 run 42490187970](https://github.com/KioskoERP/Kiosko/actions/runs/42490187970) : PASS intégral, migrations rejouées à blanc, pgTAP réussi, lint SQL réussi.
- [Deno run 42489800141](https://github.com/KioskoERP/Kiosko/actions/runs/42489800141) : PASS 19/19.
- [Admin E2E Playwright run 42489868405](https://github.com/KioskoERP/Kiosko/actions/runs/42489868405) : PASS avec backend simulé.
- [Android run 42489800194](https://github.com/KioskoERP/Kiosko/actions/runs/42489800194) : 77 tests exécutés, 1 échec sur un test d'identité SMS qui fournissait deux horodatages différents alors que la clé événementielle inclut l'horodatage fournisseur.
- Test aligné avec le contrat (même horodatage fournisseur, appareil et ID inbox différents) dans `74fa4754c68f8d5b65374ccc05b236ceb2e0d70f`.
- [Android run 42490651655](https://github.com/KioskoERP/Kiosko/actions/runs/42490651655) : en cours au dernier contrôle. Ne pas déclarer Android vert avant le verdict final et la vérification des 14 signatures.
- Recette Android sur appareil réel (Prompt 1.8), test 200 SMS, écran éteint, redémarrage, économie d'énergie, double SIM et 72 h : non exécutés sur téléphone physique.
- Recette réelle Supabase Auth/MFA : non exécutée ; le Playwright admin utilise un backend simulé.

Campagne automatisée **partiellement verte** ; statut global **JAUNE tant qu'Android n'est pas terminé et que la recette physique n'est pas faite**.


### Exécution des recettes demandées — 8 novembre 2026

- HEAD courant au début de cette mise à jour : f085a5561a6d5874dabbf9446161c2385168b5a1.
- CI courante : PostgreSQL 17 + 271 tests Python + pgTAP + SQL lint PASS (42496606467) ; Deno 19/19 PASS (42496606382) ; admin Playwright simulé PASS (42496606305). Android build/tests/signatures PASS sur la même source Android (42490651655) ; relance sur le HEAD courant 42496606542 encore en cours au moment de rédaction.
- Audit d'intégration Kiosko : le repo appelle le ledger Orange Money uniquement. Le moteur multi-services est toujours isolé ; MTN marchand donne MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED ; les autres services restent en revue. Pas de modèle de clôture journalière/ajustement dans les entités Room.
- Hiérarchie parent-enfant non présente dans le modèle outlets Supabase (pas de colonne parent/niveau/ascendance) ; tests RLS génériques ne démontrent pas les contraintes hiérarchiques demandées.
- Projet Supabase distant relu sans écriture : 23 migrations, 55 tables publiques RLS activé, 10 Edge Functions actives sur 19. kiosko-sms-recovery et sync-batch absentes. Admin E2E mock ; pas d'Auth/MFA réelle, pas d'API IA/opérateur testée, pas de téléphone Android physique disponible.
- Statut global reste **JAUNE** pour la livraison métier, malgré la CI automatisée verte. Détails et preuves dans docs/VALIDATION_PROMPT_00_2026-11-08.md.
- Aucun APK publié, déploiement Vercel, migration ou mutation de données Supabase distante. Continuer sur main ; prochaines corrections à prioriser : connexion multi-services Room/ledger, modèle clôture/ajustement, modèle et policies parent-enfant, déploiement/test des fonctions manquantes dans environnement non-production, instrumentation Android.
