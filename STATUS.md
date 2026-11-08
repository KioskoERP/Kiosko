# Kiosko — Statut d'exécution

Mise à jour : 8 novembre 2026. Dépôt cible : `KioskoERP/Kiosko`, branche `main`.

## Synthèse

| Prompt | Livrable | État code/local | Réserve d'intégration |
|---|---|---|---|
| 0.1 | Cadrage technique | Terminé/documenté | Matrice de build à confirmer |
| 0.2 | Schéma commun | Migrations 0.2–0.11 rejouées ; test de droits corrigé pour l'allowlist des SELECT RLS | Réexécuter pgTAP ; valider les privilèges sans relâcher RLS |
| 0.3 | Sécurité/RLS | Test désormais transactionnel ; SET LOCAL ROLE authenticated et claims JWT ont une portée valide | Réexécuter les scénarios et vérifier l'isolation des lignes |
| 0.4 | Provisionnement/Auth | Livrables intégrés ; migration digest corrigée vers `extensions.digest()` | Auth réelle et intégration Edge/Android à valider |
| 0.5 | Offline-first/sync | Livrables intégrés, moteur de référence testé | PostgreSQL/WorkManager et sept repositories à valider |
| 0.6 | Notifications | Contrats et migration intégrés ; doublon de contrainte traité | Rejouer les tests PostgreSQL |
| 0.7 | WhatsApp/briefings | Livrables intégrés, tests locaux exécutés | Android/WorkManager et sources métier |
| 0.8 | Abonnements/paiements | Moteur local et contrat SQL préparés | Recette PostgreSQL + intégrations réelles |
| 0.9 | Thèmes/langues/design | Imports Gradle corrigés ; compileSdk harmonisé sur 36 dans les huit modules | Réexécuter build des sept applications, tests JVM et signatures APK |
| 0.10 | Console admin | PWA FR/EN, MFA TOTP/AAL2 ; payload JSON validés et typés dans `admin-console` | `deno check` 17/17 : PASS (run 41623043983) |
| 0.11 | Sécurité APK/exports | R8, attestation de certificat au démarrage et en sync ; index d'empreinte remplacé par index partiels | Build Android et tests de signature à confirmer |
| 0.12 | IA locale | Prévisions, anomalies, score, coach, Q/R hors ligne et voix FR/EN, UI raccordée au shell | Données métier des sept apps non encore branchées |
| 0.13 | Distribution | Générateur/site FR/EN, sept fiches et guides | APK signés/URL réelles avant publication |

## Kiosko — garde-fou anti-doublon SMS (4 novembre 2026)

- Migration ajoutée : `supabase/migrations/20261104100000_kiosko_sms_duplicate_fraud.sql`.
- Synchronisation : `supabase/functions/sync-batch/index.ts` normalise `provider_code` et `transaction_id`, impose une clé canonique et refuse les mises à jour de transactions SMS immuables.
- Deuxième message avec le même identifiant, dans la même organisation, le même point de vente et le même opérateur : rejet `DUPLICATE_TRANSACTION_ID_FRAUD`, alerte serveur et `count_for_balances=false`.
- Contrats ajoutés : `supabase/tests/20261104100000_kiosko_sms_duplicate_fraud_contract.sql` et `local-schema/tests/test_kiosko_sms_duplicate_fraud.py`.
- **Non vérifié à cette révision :** migration PostgreSQL/pgTAP, Deno check et tests Python non exécutés ; aucun workflow CI n'a été lancé.
- **Périmètre non livré :** moteur complet de parsing SMS, moteur d'écritures OM/cash/commission et interface du listing/alertes. Le garde-fou anti-doublon ne rend pas à lui seul la comptabilité Kiosko opérationnelle.

## Validations GitHub Actions auditées (3 novembre 2026)

- [Deno — run 41623043983](https://github.com/KioskoERP/Kiosko/actions/runs/41623043983) : **SUCCÈS**, les 17 entrypoints sont vérifiés.
- [PostgreSQL 17 — run 41623050621](https://github.com/KioskoERP/Kiosko/actions/runs/41623050621) : supabase start et le rejeu des migrations 0.2–0.11 réussissent. pgTAP échoue sur le droit SELECT authentifié attendu mais rejeté par le test 0.2, et sur le test 0.3 dont SET LOCAL ROLE était hors transaction. Le lot courant corrige ces deux causes. Lint non atteint.
- [Android — run 41623039659](https://github.com/KioskoERP/Kiosko/actions/runs/41623039659) : les étapes Gradle/JDK/SDK passent ; la compilation échoue sur AndroidX Core 1.17.0 qui exige compileSdk 36. Les huit modules et le SDK CI sont mis à niveau à 36 dans le lot courant.

Les corrections de ce lot sont poussées sur main mais aucune exécution post-correction n'est encore disponible. Le statut global reste **JAUNE**.
## Contrôles locaux antérieurs

- `python -m unittest discover -s local-schema/tests -q` : 193/193 tests consignés dans le rapport précédent.
- Contrat JVM pur IA/version/signature/XLSX : PASS antérieur.
- Transpilation TypeScript, compilation syntaxique Python, XML Android, `node --check`, `bash -n`, génération page 7/7 et parcours Chromium simulé : PASS antérieurs.
- Ces contrôles ne remplacent pas le rejeu pgTAP, `deno check` ni les builds Gradle Android réels.

## Réserves réelles

**JAUNE au niveau intégration globale.** Les migrations 0.2–0.11 ont été rejouées sur une base locale PostgreSQL 17 propre lors du run 41610909761. Les tests pgTAP 0.2/0.3 ont échoué et le lint n'a pas été exécuté. Le type-check Deno est vert ; les corrections Android (compileSdk 36) et PostgreSQL (grants explicites + transaction RLS) nécessitent une nouvelle exécution de CI.

Aucune recette Supabase Auth/AAL2 réelle, aucun appareil Android physique, aucun APK de production signé ou publié ne sont revendiqués.

## Gouvernance et reprise

- Branche `main` uniquement ; aucun changement de branche ni PR.
- Les corrections suivent les runs 41623043983, 41623039659 et 41623050621 ; une nouvelle exécution des trois workflows est nécessaire pour certifier les derniers correctifs.
- Aucun déploiement Vercel, publication APK ou migration Supabase de production.
- La recette sur branche Supabase temporaire reste conditionnée à l'accord sur le coût horaire de 0,01344 USD/heure.

## Mise à jour d'audit — 4 novembre 2026 (révision b50e8f7)

Les informations historiques ci-dessus décrivent les résultats connus au moment de leur rédaction. Les trois validations CI ont ensuite été relancées avec succès sur le commit parent `0b8edd5a1d346a0a4df65cdeb8e3e7d09aa4c284` :
- PostgreSQL 17 / migrations / pgTAP / lint — run [41631473906](https://github.com/KioskoERP/Kiosko/actions/runs/41631473906) : **SUCCÈS**.
- Deno / 17 entrypoints Edge Functions — run [41631473855](https://github.com/KioskoERP/Kiosko/actions/runs/41631473855) : **SUCCÈS**.
- Android / sept applications / APK debug et release minifiés — run [41631473853](https://github.com/KioskoERP/Kiosko/actions/runs/41631473853) : **SUCCÈS**.

La tête actuelle `main` est `b50e8f788a925171e34585aff8d4dcb57ecc1e74` (`b50e8f7`), créée après ces runs avec le message `feat(kiosko): flag duplicate SMS transaction IDs as fraud [skip ci]`. Les validations ci-dessus prouvent donc le commit parent, pas le nouveau garde-fou anti-doublon. Aucun run Deno, PostgreSQL ou Android n'est associé à cette tête dans les vérifications observées. Le statut global du HEAD reste **JAUNE** jusqu'au test du garde-fou.

### Périmètre Kiosko restant

Le code actuel fournit le garde-fou serveur anti-doublon, mais pas encore le parseur SMS complet, le listener/importeur Android, la classification combinant numéro et nom du point de vente, l'historique sans impact comptable, la coupure et les soldes d'ouverture, le ledger OM/cash/commission, la recherche/reçus, ni l'onglet Profil. Ces éléments sont maintenant spécifiés dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`.

Aucun test n'a été lancé durant la mise à jour documentaire. Aucun déploiement, APK de production, changement Supabase distant ou publication n'a été effectué.

## Correctif de couverture anti-doublon — 4 novembre 2026

Le contrat `supabase/tests/20261104100000_kiosko_sms_duplicate_fraud_contract.sql` a été renforcé : il exécute des insertions comportementales sur des fixtures isolées pour vérifier l'identité canonique, l'isolation entre deux points de vente, la transformation d'un reçu de doublon en rejet frauduleux exclu des soldes, l'idempotence d'un retry technique, l'absence de faux positif sur un autre type d'entité et l'absence de corps SMS/PIN/OTP stockés.

Le test Python local vérifie maintenant la présence de ces scénarios dans le contrat. **Ces nouveaux tests ne sont pas exécutés dans cette correction documentaire/code ; aucune CI ou base Supabase distante n'a été lancée.** Le statut reste **JAUNE** tant que le contrat est rejoué sur PostgreSQL 17 et que Deno/Android sont revérifiés sur le HEAD livré.

## Synchronisation du statut de fraude — 4 novembre 2026

L'Edge Function ne déduit plus la fraude d'un conflit générique `SERVER_RECORD_WINS`. La migration ajoute `public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])`, une RPC SQL `SECURITY INVOKER` dont l'exécution est réservée à `service_role`. Elle retourne uniquement les statuts persistés des reçus concernés ; l'Edge Function marque une opération comme fraude seulement si PostgreSQL a enregistré `outcome=rejected` et `error_code=DUPLICATE_TRANSACTION_ID_FRAUD`. Les identifiants d'opération SMS sont validés comme UUID avant le RPC.

Les tests SQL/Python couvrent ce contrat, mais ne sont pas encore exécutés. Aucun changement Supabase distant ni CI n'a été lancé ; statut global **JAUNE**.

## Correction du contrôle pg_trigger — 4 novembre 2026

Le contrat PostgreSQL ne compte désormais que les deux déclarations de triggers sur les tables parentes `public.sync_documents` et `public.sync_receipts`. Les triggers clonés automatiquement par PostgreSQL sur les partitions de `sync_documents` ne sont plus comptés comme des déclarations supplémentaires. Cette correction évite un faux échec du test de catalogue.


## Décisions fonctionnelles validées — multi-appareils et sécurité de session (4 novembre 2026)

- L'additif Kiosko sections 12–13 précise le rattachement sécurisé des appareils, le checkpoint serveur de synchronisation différentielle, le transfert de terminal, l'audit, le verrouillage après inactivité configurable (30 minutes par défaut, choix jusqu'à 60 minutes, sans « Rester connecté ») et le déverrouillage hors connexion protégé.
- **Document intégré** dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`, commit `facd95b5a0f7bb3b72a177759da184d5695be102`.
- **État d'implémentation : non commencé / non vérifié.** Cette mise à jour est documentaire ; elle ne prouve aucun code applicatif ni test. Le statut global reste JAUNE.


## Audit session sécurisée et mode hors connexion — 4 novembre 2026

- Audit détaillé : [docs/AUDIT_SESSION_SECURITE_OFFLINE_2026-11-04.md](docs/AUDIT_SESSION_SECURITE_OFFLINE_2026-11-04.md).
- Les utilitaires PIN, biométrie, comptes locaux, Room, outbox et WorkManager existent, mais ils ne sont pas raccordés au parcours `MainActivity → ProductAppRoot`.
- Le client Android n'appelle pas encore `managed-login` ; le parcours de sélection du point de vente doit être concilié avec le contrat serveur actuel.
- Le verrouillage après inactivité configurable (30 min par défaut) n'est pas intégré au shell.
- Room utilise actuellement `Room.databaseBuilder` sans chiffrement applicatif visible. Le chiffrement de la base est un prérequis avant de déclarer le mode hors connexion sécurisé.
- **Statut : OUVERT / NON VERT.** La spécification est validée ; l'intégration Auth/session, le chiffrement local, les tests de sécurité et la recette appareil restent à faire.
- Référence de l'audit : HEAD `ac5d90f4cd128cc68c8c3b51c15ecb1aa942fa77`. Les trois workflows verts recensés sont sur le commit antérieur `0b8edd5a1d346a0a4df65cdeb8e3e7d09aa4c284` et ne certifient pas les changements ultérieurs de garde-fou SMS.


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

## Correctif du verrouillage de session — HEAD `50e0873098206642541044eb9e97229fd8be831a`

- `KioskoSessionLockPolicy.kt` : remplace l'horloge civile par `SystemClock.elapsedRealtime()`, stocke le compteur de démarrages Android et invalide tout horodatage absent, ancien ou lié à un autre démarrage.
- `KioskoAuthenticationGate.kt` : le contrôle d'inactivité et le pré-avertissement utilisent le compteur monotone ; une horloge de session invalide provoque immédiatement le verrouillage.
- `core/shared/src/test/java/com/naxa/core/security/KioskoSessionActivityClockTest.kt` : quatre tests JUnit ajoutés (même démarrage, redémarrage, retour du compteur, compteur de démarrage indisponible).
- `core/shared/build.gradle.kts` : ajout de JUnit 4.13.2 pour les tests JVM.
- Commits sur `main` : `b1801f2` (politique), `b460276` (gate), `98a5aac` (dépendance test), `50e0873` (tests).
- **Exécution des tests : non effectuée.** Aucune CI, aucun workflow, aucun déploiement et aucune migration Supabase n'ont été lancés. Le commit courant reste à valider par Gradle ; aucune preuve « vert » n'est revendiquée.
- **Réserve :** la lecture du compteur Android doit être vérifiée sur les appareils cibles ; si le système ne le fournit pas, la politique échoue volontairement en verrouillant la session.

## Fondations métier Orange Money — révision de code du 4 novembre 2026

HEAD code avant cette mise à jour documentaire : `6f6d6f64d9acd133da756729015f1d0ae2c7d749`.

**Intégré dans `core/shared` (non encore raccordé aux données persistées) :**
- `accounting/KioskoAccountingEngine.kt` : règles pures des dépôts, retraits, transferts et remontées de commission ; trois soldes XAF indépendants ; commission uniquement explicite ; historique et statuts non confirmés exclus ; refus d'un solde négatif ; anti-rejeu par ensemble obligatoire des IDs source déjà postés.
- `sms/KioskoOutletSmsIdentityMatcher.kt` : correspondance conjointe numéro + nom, normalisation des numéros camerounais et des noms ; correspondance partielle/contradictoire => AMBIGUOUS.
- `sms/KioskoOrangeMoneySmsParser.kt` : sender strict `OrangeMoney`, un seul format d'enveloppe validé à ce stade, ID CI/CO/PP/MP, montant positif en XAF, frais et commission distincts, statuts non confirmés refusés.

**Tests écrits mais NON exécutés : 27 tests JUnit** répartis entre session (4), moteur comptable (8), identité (7), parser (8). Aucun build Gradle, exécution JUnit, workflow GitHub Actions ni test sur appareil n'a été lancé.

**Non livré / ne pas déclarer vert :**
- aucun SMS BroadcastReceiver, import historique `READ_SMS`, gestion de consentement et permissions ;
- aucun modèle/DAO Room pour l'historique et les transactions, aucune transaction atomique persistante reliant source SMS et ledger ;
- aucun raccordement parser → identité → moteur, aucun traitement des préfixes/variantes non représentés par le gabarit fourni ;
- aucune activation de période comptable, soldes d'ouverture, clôtures/ajustements, recherche client, reçu ou écran listing ;
- aucun schéma Supabase complémentaire pour ces comptes et écritures. Le serveur ne reçoit pas de nouveau code Edge ou de migration dans ce lot.

**Commits code principaux :**
- Session : `b1801f2`, `b460276`, `98a5aac`, `50e0873`.
- Ledger : `45d3409`, `cd0af67`, tests `a3b765a`, `f8db664`.
- Identité : `2c6297f`, normalisation Cameroun `7aa9bfa`, tests `b21dd1d`.
- Parser : `d8f9011`, rejet montant zéro `c9bca4c`, tests `d1d0fb7`, `6f6d6f6`.

Le statut global reste **JAUNE**. Les anciens résultats CI sur un commit antérieur ne prouvent pas ces ajouts.

## Résolveur de classification SMS — 4 novembre 2026

- Fichier : `core/shared/src/main/java/com/naxa/core/sms/KioskoOrangeMoneyClassificationResolver.kt`.
- Le couple libellé + rôle du point de vente contrôle le mapping : dépôt/émetteur, retrait/bénéficiaire, transfert générique selon émetteur ou bénéficiaire. Une contradiction renvoie `NeedsReview`.
- Les statuts CONFIRMED/FAILED/CANCELLED/PENDING sont conservés ; seul CONFIRMED et dans la période peut ensuite être accepté par le moteur comptable.
- Sept tests JUnit ajoutés : `KioskoOrangeMoneyClassificationResolverTest.kt`.
- Total : **34 tests sources ajoutés, aucun exécuté**. L'intégration Room/outbox/écrans reste ouverte ; statut **JAUNE**.
- Commit : `32de0f5` (résolveur), `7aabd50` (tests).

## Raccordement local OrangeMoney — état au 5 novembre 2026

HEAD de code avant cette mise à jour documentaire : `588a342864988b04b35ee488e1c585293416b5ab`.

### Livré dans `main`

- **Room v7** : entités `KioskoSmsOutletSettingsEntity`, `KioskoAccountingOpeningEntity`, `KioskoSmsTransactionEntity`, `KioskoLedgerEntryEntity`, DAO et migrations 4→5→6→7.
- **Import historique** : lecture de la boîte SMS Android, expéditeur exact `OrangeMoney`, extraction du seul format confirmé, stockage de champs structurés uniquement, ID de ligne Android utilisé pour dédupliquer l'import et la réception directe.
- **Récepteur direct** : `KioskoSmsBroadcastReceiver`, manifest Kiosko seulement, contrôle du consentement et des deux permissions, usage de la session chiffrée. Le corps SMS n'est pas écrit ni loggé.
- **Comptabilité locale** : source, mouvements OM/cash/commission et outbox sauvegardés atomiquement dans Room. Déduplication locale par ID transactionnel, et serveur conserve son contrôle indépendant par clé `sms:provider:transaction_id`.
- **Coupure d'ouverture** : import terminé, consentement et permissions actifs, trois soldes d'ouverture non négatifs, ouverture unique par organisation/point de vente. Les messages pré-coupure restent historiques.
- **Autorisations** : rôles owner/mother_account/org_admin/manager exigés pour configuration, import et activation ; identité commerciale verrouillée après ouverture. Consentement révocable, recontrôlé dans la transaction.
- **UI Kiosko** : paramétrage, consentement, import, soldes d'ouverture, soldes courants, recherche par numéro client, partage/impression du reçu PDF.

### Preuves et statut

- **40 tests JUnit écrits** : session (4), moteur comptable (8), identité POS (7), parser (8), classification (7), identité d'événement SMS (6).
- **Tests exécutés : 0.** Aucun `gradle test`, aucune compilation Android et aucun build APK n'ont été lancés sur ce HEAD.
- **CI non lancée** : les commits utilisent `[skip ci]` conformément aux règles du dépôt, qui demandent une autorisation écrite spécifique avant tout workflow.
- **Aucune mutation Supabase distante**, migration de production, déploiement Vercel ou publication APK dans ce lot.
- Les contrôles par lecture GitHub confirment les contenus poussés, pas la compilation ou l'exécution Android.

### Écarts encore ouverts — ne pas déclarer vert

1. Le parser supporte le gabarit SMS réel fourni à ce jour uniquement. Variantes CI/CO/PP/MP et messages clients/POS non encore confirmés par fixtures supplémentaires ; le timestamp transactionnel utilise actuellement la date de réception/import.
2. Pas de moteur de clôture journalière automatique, de réouverture/ajustement post-clôture avec justificatif, ni compilation et comparaison mensuelles.
3. Pas de hiérarchie parent/enfant et contrôle centralisé du SIM commercial par compte mère.
4. Pas de table comptable métier typée/agrégats RLS côté Supabase, ni de restauration descendante du ledger sur un second appareil. Les événements sont synchronisés en enveloppes `sync_documents`.
5. Le reçu est un PDF partageable avec empreinte de provenance existante, **pas une signature cryptographique vérifiable**.
6. Les permissions `READ_SMS` et `RECEIVE_SMS` sont restreintes au niveau Android : l'installateur doit les autoriser explicitement ; l'invite runtime seule ne garantit pas qu'elles seront accordées.
7. Migrations Room v7 et réception SMS à valider sur appareils Android réels.

**Statut Kiosko OrangeMoney : JAUNE — implémentation locale raccordée, mais non compilée/testée sur la révision exacte et périmètre métier encore incomplet.**  
**Prochaine étape pour la preuve verte :** autoriser les workflows Android, PostgreSQL et Deno ; corriger tous les échecs sur le HEAD exact ; ensuite recette Room/permissions sur appareil. Les clôtures, hiérarchie et ledger serveur nécessiteront leurs propres tranches avant le vert métier global.


## Correctif comptable — commissions sur transferts (5 novembre 2026)

- Le classificateur SMS met désormais `commissionXaf=null` pour `TRANSFER_SENT` et `TRANSFER_RECEIVED`.
- Le moteur refuse toute commission strictement positive sur un transfert et renvoie `INVALID_COMMISSION` sans mouvement comptable.
- Les tests source couvrent le transfert entrant/sortant sans commission, la suppression d'une commission issue du SMS et le rejet d'un montant positif directement injecté au moteur.
- **Validation non exécutée à ce stade** : le nombre de tests source passe de 40 à 42 ; aucun nouveau résultat Gradle/JUnit n'est encore disponible. Le statut reste JAUNE.

## Prompt 1.1 — correctif parseur OrangeMoney — 5 novembre 2026

Code livré sur main :
- Le parseur filtre OTP/PIN et messages de code personnel avant de produire un résultat susceptible d'être stocké ; ces messages sont ignorés par le repository.
- Le champ Nouveau Solde est extrait au format décimal canonique texte, stocké dans Room, inclus au payload structuré et imprimé sur le reçu ; il n'entre jamais dans les calculs du ledger.
- Room version 8 ; migration locale additive 7→8 ; parseur version 2 ; trois nouveaux tests JUnit source.

Preuve réalisée : un harnais Kotlin local compilé avec kotlinc a passé la fixture OrangeMoney confirmée, l'extraction de 1105.75, les filtres OTP/PIN, le cas de solde invalide et le rejet d'un sender non exact.

Non exécuté : Gradle/JUnit, build Android, migration Room sur appareil, workflows CI. Aucun workflow ni déploiement n'a été lancé. Aucun changement Supabase distant n'a été appliqué.

État : JAUNE. Un seul gabarit de transaction est confirmé ; les variantes de SMS restent à vérifier. La date métier reste dérivée du timestamp Android. Les clôtures, hiérarchie, ledger serveur et signature cryptographique du reçu sont hors de ce correctif.


## Instantané courant — audit multi-services SMS et IA — 5 novembre 2026

HEAD de la présente tranche avant mise à jour documentaire : `9272a761cf3e7b508ab4a64ec59dc25c074cca03`.

### Code ajouté ou élargi
- `KioskoSmsServiceCatalog.kt` : Orange Money, MTN Mobile Money, Wave, Camtel, crédit/eRecharge, forfaits Internet Orange/MTN, Nexttel, Yoomee, ENEO, Camwater, Canal+, StarTimes, DStv, Express Union, Western Union, MoneyGram, frais scolaires/concours, transport, assurances, paiements internationaux, taxes/administratif et Autre service. Natures reconnues : dépôt/retrait, transferts, approvisionnement/déstockage, commissions, achat/vente de crédit, Good Deal, paiement marchand, factures, abonnements, SIM, identification, remises et services divers.
- Expéditeurs exacts confirmés : `OrangeMoney` et `MobileMoney` seulement. Les autres services sont détectés par nom/contenu sans supposer un expéditeur officiel.
- `KioskoMtnMobileMoneySmsParser.kt` : parse le format réel fourni pour le paiement marchand AXX, dont 2 550 XAF et l'ID 19112393907. L'identité AXX exige nom et numéro concordants. Le solde de 43 XAF est celui du payeur, non le float AXX.
- Le récepteur Android et l'import historique acceptent des candidats multi-services; ils ne sont plus filtrés uniquement sur OrangeMoney.
- `KioskoSmsAiRoutingPolicy.kt`, `KioskoSmsIntelligenceApiClient.kt` et `supabase/functions/sms-intelligence/index.ts` préparent le traitement local-first et les adaptateurs Gemini/Groq/OpenRouter. `parser_rules` dispose d'une politique RLS de lecture des règles actives et le client Android sait les lire.
- Aucune clé API configurée, aucun appel payant, aucune Edge Function déployée. Le flux Android de réception ne déclenche pas encore automatiquement le client IA; aucune proposition n'est publiée automatiquement dans le catalogue partagé.

### Audit des soldes/avoirs
- Le moteur `KioskoAccountingEngine` ne gère actuellement que `OM_FLOAT`, `CASH_STOCK` et `COMMISSION`.
- Floats MTN/Wave/Camtel, stocks de crédit/eRecharge par réseau, stock de cartes SIM et soldes propres à Canal+, ENEO, Camwater, StarTimes, DStv, Express Union et autres services ne sont pas implémentés dans le ledger.
- Les SMS non couverts vont en revue sans écriture comptable. Les paiements marchands MTN AXX restent en revue jusqu'à l'ajout du float MTN dédié. Les candidats génériques dépourvus d'ID ne disposent pas encore d'une voie de synchronisation serveur dédiée.
- Les formats de SMS des services autres qu'Orange Money et le modèle MTN AXX ne sont pas inventés : leurs expéditeurs/formats doivent être confirmés sur corpus réel ou classés par IA, puis validés.

### Tests et limites
- Tests sources ajoutés pour le parseur MTN AXX et la matrice des familles de services.
- **Tests JUnit/Gradle, build Android, validations Deno/PostgreSQL et recette appareil non exécutés** sur ce HEAD.
- Aucun workflow CI, aucune migration Supabase distante, aucun déploiement, aucune APK publiée.
- Voir `docs/KIOSKO_SMS_SERVICES_AUDIT.md` pour la matrice détaillée et les absences.

**Statut : JAUNE.** Le catalogue/détection multi-services et l'extraction MTN AXX sont préparés; la couverture de parsing, les comptes par réseau/service, le pipeline d'apprentissage partagé et les validations locales restent incomplets.


### Complément IA / règles partagées — 5 novembre 2026
- `sms-intelligence` enregistre les propositions anonymisées structurées dans `public.parser_rules` en `enabled=false`, après authentification et vérification de l'accès actif à Kiosko; seuil minimal confiance 0,90 + deux marqueurs; aucune donnée SMS brute n'est inscrite.
- Le client Android expose la lecture des règles actives et reçoit les indicateurs `rule_candidate_saved` / `rule_candidate_enabled`.
- Les candidats ne sont pas automatiquement activés. Il manque les tests de régression multi-exemples, la promotion, l'interpréteur local et le raccordement automatique du client IA au flux d'import/réception.
- HEAD code vérifié avant cette note documentaire : `87d8a9fdbf1049bf64230d9ff714b7497374caca`; harnais Kotlin ciblé sur le parseur MTN AXX : **PASS**. Ce PASS ne remplace ni les JUnit, ni la compilation Android, ni le test Edge Function.

## Mise à jour d'exécution — moteur multi-services et confidentialité IA — 5 novembre 2026

Révision de code contrôlée : `f03b1b55bdcae222090653a923a473728911cdda` (branche `main`).

### Corrections appliquées
- Ajout de `MERCHANT_PAYMENT_RECEIVED` au moteur comptable multi-services : l'opération augmente le float du réseau correspondant, sans mouvement de caisse et sans commission implicite. Cela prépare le traitement du SMS de paiement marchand MTN AXX, sans l'activer encore dans le repository.
- Les mouvements de float réseau/service et les achats de stock refusent toute commission non nulle non prévue par leur modèle. Les dépôts/retraits, paiements de service et revenus rejettent une commission supérieure au montant de l'opération. Le transfert inter-réseaux renvoie une erreur de commission explicite.
- Le redactor IA masque les numéros, dates, noms composés, noms en majuscules, références de transaction CI/CO/PP/MP, références alphanumériques et e-mails. Les jetons de remplacement sont protégés contre un deuxième masquage. Les codes XAF/FCFA et montants restent visibles pour classification.
- Ajout de tests JUnit pour la réception marchand MTN, les garde-fous de commission et la minimisation PII avant IA.

### Vérifications
- Harnais Kotlin ciblé `kotlinc` : **PASS** pour les scénarios du moteur et le masquage du SMS d'exemple.
- JUnit/Gradle, build Android, tests Deno, PostgreSQL, appareil Android : **NON EXÉCUTÉS** sur cette révision.
- Aucun run CI demandé/déclenché; aucun déploiement, changement Supabase distant, secret IA, appel à un fournisseur ou APK publié.

### Points encore ouverts — bloquants pour le vert
1. Brancher le ledger multi-services dans Room et dans le repository; ajouter les soldes d'ouverture par compte et le calcul des soldes réseau/service.
2. Connecter le chemin IA au flux de réception/import uniquement après ajout d'un consentement IA explicite distinct du consentement SMS, contrôles de redaction et activation fournisseur facultative.
3. Stocker/synchroniser les messages génériques à identifiant transactionnel absent sans leur inventer d'identifiant fournisseur; les garder en revue et hors comptabilité.
4. Ajouter des fixtures SMS réelles validées pour chaque opérateur/service et des tests de non-régression par format.
5. Exécuter les validations Android/JUnit, Deno et PostgreSQL dans un environnement de test autorisé.

**Statut global : JAUNE, non vert.** La présence du catalogue n'est pas assimilée à une prise en charge de parsing ou de comptabilité effective.

### Passation du canevas Kiosko — 5 novembre 2026
- Le Prompt 1.1 est la tranche OrangeMoney précédente; sa fiche identifie **Prompt 1.2** comme la prochaine étape : cohérence des ouvertures OM/cash/commission, idempotence et file de revue. L'utilisateur a confirmé la poursuite.
- Tests sources supplémentaires : gabarit OrangeMoney confirmé → chemin local; empreinte mise en cache → chemin local; format inconnu → candidat à l'IA seulement; SMS sans signal métier → ignoré.
- Aucun appel fournisseur n'est réalisé; l'IA demeure désactivée du pipeline Android jusqu'au consentement explicite distinct et à la configuration des secrets côté backend.
- Détail de la passation : `docs/PASSATION_KIOSKO_PROMPT_1.2_2026-11-05.md`.

### Prompt 1.2 — contrôle initial de la file d'activation — 5 novembre 2026

Révision de code contrôlée : `b19b5e45aa1f9834e1e8e61796865e729a0ced86`.

- Défaut corrigé : `pendingActivationTransactions` excluait les transactions sans ID; elles ne pouvaient donc jamais être classées après l'import historique.
- La file inclut désormais tous les événements `PENDING_ACTIVATION`. `KioskoSmsActivationPolicy` classe d'abord la date : antérieure à l'ouverture → `HISTORICAL`; à/au-delà de l'ouverture sans champs requis → `NEEDS_REVIEW`; champs complets → poursuite du classificateur local.
- Aucun identifiant fournisseur n'est inventé. Les lignes sans ID restent hors ledger et hors synchronisation structurée tant que le contrat serveur n'accepte pas les événements sans transaction ID.
- Le formulaire indique que les candidats multi-services sont détectés, que l'identité saisie est OrangeMoney, et que le consentement SMS n'autorise aucun transfert vers une IA.
- Harnais Kotlin ciblé pour `KioskoSmsActivationPolicy` : **PASS**. JUnit/Gradle et Room sur Android restent non exécutés.

**Prompt 1.2 reste en cours et JAUNE** : la cohérence complète des trois soldes, la vérification runtime de l'idempotence, la synchronisation des entrées de revue et le ledger multi-services Room ne sont pas encore validés.

## Avancement Prompt 1.2 — soldes, idempotence et revue — 7 novembre 2026

Révision de code vérifiée : `6f5b3d5220a21614173f8b50bfa6710ef7840a1d`.

### Corrections appliquées
- Les événements `PENDING_ACTIVATION` sans `transaction_id` sont inclus dans la file d'activation. `KioskoSmsActivationPolicy` applique la coupure avant la complétude du SMS : événement antérieur → `HISTORICAL`; événement courant incomplet/sans ID → `NEEDS_REVIEW`; horodatage invalide → `NEEDS_REVIEW`.
- Le ledger OM refuse une commission négative ou supérieure au montant de la transaction; les rejets conservent les trois soldes inchangés. Les frais client restent absents de l'API comptable.
- La file Room `reviewQueue` couvre `PENDING_ACTIVATION`, `PENDING_CLASSIFICATION`, `NEEDS_REVIEW`, `FAILED`, `CANCELLED`, `PENDING` et `DUPLICATE_FRAUD`. Le repository expose la file et l'écran l'affiche avec actualisation même si elle est vide.
- Les événements sans ID ne reçoivent aucun faux identifiant fournisseur et restent hors synchronisation structurée tant que le contrat serveur ne les accepte pas.
- Le redactor conserve un marqueur `[SECRET_DATA]`; la politique renvoie `RequiresManualReview` pour OTP/PIN/code secret et le repository classe ce cas hors route IA. Le consentement SMS n'autorise pas l'envoi à un fournisseur.
- Le code d'intake générique ne nomme plus les SMS inconnus comme « non OrangeMoney »; le résultat est maintenant `IGNORED_NON_SERVICE`.

### Preuves de validation disponibles
- Harnais Kotlin/JVM ciblé (comptabilité, activation, redaction) : **12/12 assertions PASS**. Ce harnais ne remplace pas les tests JUnit/Gradle du dépôt.
- Contrôle de cohérence des sources sur GitHub : **11/11 invariants PASS** (query d'activation sans filtre d'ID, ordre de coupure, validation des trois soldes, commission plafonnée, revue visible, consentement non-IA, blocage secret).
- Test de contrat ajouté : `local-schema/tests/test_kiosko_prompt12_accounting_review.py`. Il n'a pas été exécuté via `unittest discover` dans cette session.

### Restant avant le vert
1. Exécuter JUnit/Gradle, Room/KAPT et compilation Android. Le dépôt ne contient pas `gradlew` et aucun Gradle système n'est disponible dans l'environnement.
2. Exécuter le test Python de contrat, les tests Deno et les contrats PostgreSQL sur une base jetable autorisée.
3. Tester sur appareil : import historique, activation, événements sans ID, doublons, file de revue et non-régression SMS.
4. Brancher le ledger multi-services à Room et aux soldes d'ouverture par réseau/service; aujourd'hui le moteur multi-services reste pur Kotlin non appelé par le repository.
5. Connecter réellement le fournisseur IA seulement après consentement IA distinct, opt-in fournisseur et validation complète de la minimisation; aucun appel distant n'a été effectué.

**Statut global : JAUNE, non vert.** Aucun CI, build APK, déploiement, migration Supabase distante, accès production ou appel fournisseur n'a été déclenché.

### Correctif MTN AXX — finalisation par fournisseur — 7 novembre 2026

HEAD contrôlé : `e8bdca7759adbf08852536b71dcaa1886e6710f3`.

- Défaut confirmé : un SMS MTN AXX confirmé passait dans `parsedFrom()` du parseur OrangeMoney; le libellé `MERCHANT_PAYMENT` n'appartient pas à l'enum OrangeMoney et pouvait faire échouer la transaction Room pendant l'activation.
- Correction : `finalizePendingTransaction` détecte `mtn_mobile_money` avant tout appel au parseur OrangeMoney et délègue à `finalizeMtnPendingTransaction`.
- Un paiement confirmé avec perspective `MERCHANT_BENEFICIARY` reste `NEEDS_REVIEW` avec `MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED`; identité ambiguë/non identifiée reste en revue; statuts non confirmés sont préservés. Aucun faux mouvement OM ou MTN n'est posté.
- Politique pure `KioskoMtnFinalizationPolicy` et tests JUnit ajoutés; contrat Python couvre désormais la branche de dispatch.
- Harnais Kotlin/JVM ciblé : **15/15 PASS** (moteur OM, activation, redaction, finalisation MTN). Contrôles sources GitHub : **12/12 PASS**.

Le float MTN n'est toujours pas intégré au ledger Room; ce correctif empêche l'exception et garantit le traitement prudent, il ne comptabilise pas encore AXX. JUnit/Gradle complet, Android, PostgreSQL, Deno et recette appareil restent à exécuter. Statut **JAUNE**.


## Campagne transversale Prompt 00 — 8 novembre 2026

Rapport détaillé : [docs/VALIDATION_PROMPT_00_2026-11-08.md](docs/VALIDATION_PROMPT_00_2026-11-08.md).

- Contrats Python : **271/271 PASS** après réalignement de quatre contrats obsolètes.
- Edge Functions : **19/19 PASS** avec Deno ; le comptage CI a été corrigé de 17 à 19.
- Console admin : parcours navigateur Playwright **PASS** avec backend simulé.
- Android sept applications : build debug/release, JUnit et vérification des APK **en cours** au dernier contrôle.
- PostgreSQL 17 : replay relancé après correction de la dernière migration ; pgTAP et lint **en attente du verdict du job**.
- Pas de test Android instrumenté ni de recette sur appareil physique dans le dépôt ; Supabase Auth/MFA réelle non testée.

**Verdict : JAUNE.** Ne pas déclarer le Prompt 00 vert tant que le build Android et le replay PostgreSQL/pgTAP/lint n'ont pas terminé avec succès.


### Addendum validation — 8 novembre 2026

- PostgreSQL run 42490187970 : **PASS complet** — démarrage de stack locale, rejeu et reset des migrations, pgTAP (`All tests successful`), lint SQL niveau error.
- Deno run 42489800141 : **PASS 19/19**.
- Playwright admin run 42489868405 : **PASS**, backend simulé.
- Android run 42489800194 : 77 tests, 1 échec sur l'identité SMS (horodatage incohérent dans le test) après compilation des variantes. Test révisé dans le commit `74fa4754c68f8d5b65374ccc05b236ceb2e0d70f`.
- Android run 42490651655 : **EN COURS** au dernier contrôle ; build, JUnit et apksigner non confirmés.

Statut de campagne : **JAUNE en attente du verdict Android**. Tests physiques sur 4–5 téléphones, batterie/rafale/72 h et vrai Supabase Auth/MFA restent distincts et non exécutés.


## Recettes complémentaires — état consolidé du 8 novembre 2026

HEAD de référence : f085a5561a6d5874dabbf9446161c2385168b5a1. PostgreSQL 17/Python 271/pgTAP/lint **PASS** (run 42496606467), Deno 19/19 **PASS** (run 42496606382), Admin Playwright simulé **PASS** (run 42496606305). Android 7 debug + 7 release, JVM partagé et signatures **PASS** sur source équivalente (run 42490651655 ; relance du HEAD 42496606542 encore en cours au dernier contrôle).

La recette intégrée Kiosko reste **JAUNE** : Orange Money seulement est raccordé au ledger du dépôt Android ; moteur multi-services non raccordé, MTN et autres services encore en revue, clôtures/ajustements absents, hiérarchie parent-enfant absente du schéma, Auth/MFA réelle et appareils physiques non testés. Le projet Supabase distant a 10 fonctions Edge actives sur 19 ; kiosko-sms-recovery et sync-batch manquent notamment. Rapport détaillé : [VALIDATION_PROMPT_00_2026-11-08.md](docs/VALIDATION_PROMPT_00_2026-11-08.md).

Précontrôle Supabase distant strictement en lecture seule : 23 migrations, 55 tables publiques avec RLS activé ; Advisors à suivre (9 fonctions SECURITY DEFINER, un doublon d'index WARN). Aucun déploiement, migration distante, publication APK ou appel API fournisseur.
