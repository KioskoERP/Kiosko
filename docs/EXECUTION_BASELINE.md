# Kiosko — Journal d'exécution et état de référence

Mise à jour : 2 novembre 2026. Dépôt `KioskoERP/Kiosko`, branche `main`.

## Sources et invariants

- Les prompts communs et les sept cahiers des charges du dépôt restent la source normative.
- Une donnée de rôle n'est jamais acceptée depuis `user_metadata`; l'autorisation est déterminée côté serveur par les rôles administratifs et les politiques RLS.
- La PWA n'embarque jamais de clé `service_role`.
- Les transactions, opérations sensibles et événements d'audit doivent être transactionnels côté serveur.
- Aucun code PIN, OTP, mot de passe, SMS brut ou secret ne doit être transmis à l'assistant IA distant ni aux messages préparés WhatsApp.
- Les valeurs XAF sont des entiers ; les calculs de pourcentage et de score doivent rejeter NaN/Infinity.
- Les APK et URLs de téléchargement restent non publiés tant qu'une release réellement signée n'est pas enregistrée.
- Aucun build, test, migration ou résultat simulé ne doit être présenté comme une preuve d'intégration réelle.

## Architecture

Sept applications Android natives Kotlin/Compose, modules `:app`, `:apps:bootik`, `:apps:zipple`, `:apps:naxa-services`, `:apps:cotiz`, `:apps:loyable`, `:apps:naxa-hotel` et noyau `:core:shared`. Backend Supabase partagé. Distribution privée APK.

Cible technique issue du cadrage 0.1 : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26. La configuration réellement compilée reste à valider sur environnement Android.

## Journal des prompts

| Prompt | Périmètre | Livrable local | État |
|---|---|---|---|
| 0.1 | Cadrage, pile, applications, licences et distribution | Décisions et passation | Terminé/documenté |
| 0.2 | Schéma commun, données, queue, dictionnaire, FR/EN | 3 migrations additives + tests 15/15 | Préparé ; PG à exécuter |
| 0.3 | RLS, rôles, scope, helpers, récupération paiement | Migration + 35 policies + tests modèle 15/15, statique 19/19 | Préparé ; PG à exécuter |
| 0.4 | Provisionnement et Auth administrés | Migration, Edge Function, modèle et écrans | Local livré ; Auth/PG à tester |
| 0.5 | Offline-first/synchronisation | Room/outbox, Worker, Edge Function, moteur de référence | Local livré ; PG/Android à tester |
| 0.6 | Notifications | politiques, WorkManager, inbox et FCM préparés | Local livré ; Android/FCM à tester |
| 0.7 | WhatsApp et briefings | templates sûrs, worker quotidien et migration | Local livré ; Android/PG à tester |
| 0.8 | Abonnements, paiements et restrictions | moteur et migration | Local livré ; PG à tester |
| 0.9 | Design system, thèmes et langues | UI partagée, trois typographies provisionnées | Local livré ; build Android à tester |
| 0.10 | Console admin | PWA FR/EN, TOTP/AAL2, 6 KPI, paiement/client/réglages | Local livré ; Auth/PG à tester |
| 0.11 | Signature/version APK et exports | attestation, R8, PDF/XLSX, scripts | Local livré ; APK/appareil à tester |
| 0.12 | Assistant IA | moteur local, Q/R hors ligne, voix FR/EN, API optionnelle | Local livré ; données métier à brancher |
| 0.13 | Téléchargements et mise à jour | site statique généré, sept applications et guides | Local livré ; release signée non créée |

## Preuves de la dernière exécution locale

- 192/192 tests Python PASS (`python -m unittest discover -s local-schema/tests -q`).
- Contrat JVM pur IA/version/signature/XLSX PASS.
- 19 fichiers TypeScript transpilés sans erreur syntaxique ; aucun type-check Deno.
- 20 fichiers Python compilés, 25 fichiers XML analysés, 2 JavaScript et 2 scripts shell validés.
- Page de distribution générée et contrôlée : 7/7 fiches et logos.
- Parcours Chromium simulé via faux client Supabase : connexion, MFA/TOTP simulé, six KPI, paiements, clients, réglages/catalogues.
- Recette navigateur simulée uniquement ; pas de preuve d'auth réelle.

Commande : `scripts/verify-prompts-0.10-0.13.sh`.

## Intégration à terminer avant le vert global

1. Base PostgreSQL 17 temporaire : appliquer dans l'ordre les migrations 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.8.1, 0.10 et 0.11 ; exécuter les scripts de contrats et vérifier RLS/GRANTs/advisors.
2. Android : fournir JDK/Gradle/SDK et compiler les sept APK, vérifier la tâche Poppins, Compose, Room/KAPT, R8, exports et manifest merge ; tester sur appareils.
3. Edge Functions : `deno check` et runtime avec secrets factices dans un projet de test ; tester Auth AAL2/rôle `platform_admin` réel.
4. Raccordement : installer le bootstrap offline/version dans chaque Application et brancher les adaptateurs IA aux repositories métier réels.
5. Distribution : construire et signer de vrais APK avec le keystore externe, calculer les empreintes, enregistrer les releases ; ne pas publier sans autorisation distincte.

## Git et services

HEAD `main` observé avant intégration : `e97ce539b434728556afebe567623edfe5185628`. Les livrables sont conçus comme patch incrémental au-dessus de ce commit. Toute intégration Git doit être un fast-forward avec expected SHA.

La présente autorisation permet les corrections, commits et push sur `main` et les tests sur un environnement Supabase/PostgreSQL temporaire. Une branche Supabase coûte 0,01344 USD/heure ; aucun coût ne doit être engagé sans consentement spécifique. Aucun déploiement Vercel, aucune CI, publication APK, ni mutation de production n'est autorisé.


## Intégration des prompts 0.4–0.13

- Les artefacts 0.4–0.13 sont intégrés à partir du HEAD initial `e97ce539b434728556afebe567623edfe5185628` ; les migrations horodatées existantes 0.2/0.3 ont été conservées et les migrations 0.4–0.11 ajoutées dans l'ordre.
- Contrôles locaux réexécutés : 193/193 tests Python, contrat JVM pur, 19 fichiers TypeScript transpilés, 20 scripts Python compilés, 25 XML parsés, deux JS et deux shell validés, site de téléchargement généré pour 7/7 apps, parcours Chromium simulé.
- Le certificat APK est maintenant envoyé au contrôle de version au démarrage ; l'Edge Function compare le certificat au build installé et à la clé active et journalise un incident avant refus.
- L'assistant local est affiché dans le shell partagé des sept applications. Les agrégats métier sont encore indisponibles tant que les repositories métier ne les fournissent pas.
- Validation d'intégration non réalisée : migrations PostgreSQL 17, build Android/Gradle, runtime Deno, Supabase Auth/MFA réel et appareils.
- Aucun déploiement Vercel, aucune publication APK, aucune mutation de Supabase production et aucune CI n'ont été exécutés.


## Kiosko — garde-fou anti-doublon SMS (4 novembre 2026)

Le flux de synchronisation Kiosko traite désormais un enregistrement `sms_transaction` avec une identité canonique formée de l'opérateur et de l'identifiant transactionnel normalisés. Une deuxième insertion avec la même clé, dans la même organisation et le même point de vente, est transformée en rejet `DUPLICATE_TRANSACTION_ID_FRAUD`, enregistrée dans `kiosko_sms_duplicate_fraud_alerts` et renvoyée avec `count_for_balances=false`. Les répétitions techniques d'une même requête réutilisent le même UUID d'opération ; chaque nouveau SMS doit avoir un UUID distinct.

Migration : `supabase/migrations/20261104100000_kiosko_sms_duplicate_fraud.sql`. Edge Function : `supabase/functions/sync-batch/index.ts`. Contrats : `supabase/tests/20261104100000_kiosko_sms_duplicate_fraud_contract.sql` et `local-schema/tests/test_kiosko_sms_duplicate_fraud.py`.

**Statut : code ajouté, tests non exécutés et aucune CI lancée.** Ce garde-fou ne livre pas encore le parseur SMS complet, les écritures de float OM/stock cash/commission, ni l'écran Kiosko du listing et des alertes. Les règles métier détaillées sont consignées dans `docs/KIOSKO_ORANGE_MONEY_SMS_ACCOUNTING.md`.

## Mise à jour d'audit — 4 novembre 2026 (révision b50e8f7)

Les informations historiques ci-dessus décrivent les résultats connus au moment de leur rédaction. Les trois validations CI ont ensuite été relancées avec succès sur le commit parent `0b8edd5a1d346a0a4df65cdeb8e3e7d09aa4c284` :
- PostgreSQL 17 / migrations / pgTAP / lint — run [41631473906](https://github.com/KioskoERP/Kiosko/actions/runs/41631473906) : **SUCCÈS**.
- Deno / 17 entrypoints Edge Functions — run [41631473855](https://github.com/KioskoERP/Kiosko/actions/runs/41631473855) : **SUCCÈS**.
- Android / sept applications / APK debug et release minifiés — run [41631473853](https://github.com/KioskoERP/Kiosko/actions/runs/41631473853) : **SUCCÈS**.

La tête actuelle `main` est `b50e8f788a925171e34585aff8d4dcb57ecc1e74` (`b50e8f7`), créée après ces runs avec le message `feat(kiosko): flag duplicate SMS transaction IDs as fraud [skip ci]`. Les validations ci-dessus prouvent donc le commit parent, pas le nouveau garde-fou anti-doublon. Aucun run Deno, PostgreSQL ou Android n'est associé à cette tête dans les vérifications observées. Le statut global du HEAD reste **JAUNE** jusqu'au test du garde-fou.

### Périmètre Kiosko restant

Le code actuel fournit le garde-fou serveur anti-doublon, mais pas encore le parseur SMS complet, le listener/importeur Android, la classification combinant numéro et nom du point de vente, l'historique sans impact comptable, la coupure et les soldes d'ouverture, le ledger OM/cash/commission, la recherche/reçus, ni l'onglet Profil. Ces éléments sont maintenant spécifiés dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`.

Aucun test n'a été lancé durant la mise à jour documentaire. Aucun déploiement, APK de production, changement Supabase distant ou publication n'a été effectué.


## Décisions validées supplémentaires — Kiosko (4 novembre 2026)

La spécification détaillée figure dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`. Elle complète la baseline Kiosko avec le parcours d'installation, l'import historique non comptabilisant, les soldes d'ouverture et l'heure de coupure, la classification par identité combinée numéro + nom, la recherche/reçu, le profil multi-points de vente, les permissions SMS et les tests de non-régression.

Les permissions Android READ_SMS et RECEIVE_SMS sont des permissions dangereuses fortement restreintes ; l'installateur enregistré doit les autoriser explicitement. La distribution privée par APK ne suffit donc pas à garantir leur obtention. Pour Google Play, les cas SMS-based financial transactions et SMS-based money management apparaissent parmi les exceptions soumises à déclaration et revue ; aucune approbation n'est présumée. Références : https://developer.android.com/reference/android/Manifest.permission et https://support.google.com/googleplay/android-developer/answer/10208820.

## Durcissement du contrat anti-doublon — 4 novembre 2026

Le test pgTAP du garde-fou anti-doublon ne se limite plus au catalogue : il exerce les triggers avec des reçus de test, vérifie la clé canonique, l'isolation par point de vente, l'idempotence et le filtrage des données sensibles. Le test Python ajoute des assertions de traçabilité. Les fichiers sont modifiés mais les tests ne sont pas encore exécutés ; les preuves de validation antérieures restent attachées au commit parent et ne sont pas transférées au nouveau HEAD.

## Statut anti-doublon piloté par le reçu persistant — 4 novembre 2026

L'Edge Function récupère après l'apply batch le statut des opérations SMS via `public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])`. La fonction est `SECURITY INVOKER`, n'expose que les colonnes d'idempotence nécessaires et est exécutable uniquement par `service_role`. Le retour Android indique fraude uniquement si le reçu DB a été modifié par le trigger en rejet frauduleux. Les UUID d'opération sont vérifiés avant la synchronisation.

## Vérification des triggers partitionnés — 4 novembre 2026

Le contrat de migration compte les triggers par relation déclarante (`tgrelid`) afin d'exclure les copies automatiques que PostgreSQL installe sur les partitions enfants.

## Mise à jour Kiosko — ledger multi-services et routage IA — 5 novembre 2026

Révision code vérifiée : `f03b1b55bdcae222090653a923a473728911cdda`.

Le composant comptable multi-services est renforcé sur les règles de commission et accepte maintenant un paiement marchand reçu sur un float réseau dédié. Le masquage avant analyse distante a été renforcé (numéros, noms, références transactionnelles et e-mails) et des tests JUnit ciblés ont été ajoutés.

Ces ajouts ne changent pas le statut d'intégration : `KioskoMultiServiceAccountingEngine` n'est pas encore branché au repository/Room; le SMS MTN AXX n'est donc pas encore comptabilisé par ce moteur. Le client IA Android reste non appelé depuis le flux de réception/import et aucun consentement IA séparé n'est stocké. Aucun secret, appel API, déploiement Supabase/production, build APK ou run CI n'a été exécuté sur cette mise à jour.

Le contrôle local par harnais Kotlin ciblé est **PASS**. Les tests JUnit/Gradle et la compilation Android restent à exécuter en environnement local de build autorisé. **Prompt actif : travaux de construction/raccordement Kiosko multi-services et IA après le socle commun 0.1–0.13; le chantier ne peut pas être déclaré vert.**

### Position du canevas Kiosko — 5 novembre 2026
La passation source `docs/PASSATION_KIOSKO_PROMPT_1.1.md` fixe **Prompt 1.2** comme étape suivante : soldes d'ouverture OM/cash/commission, idempotence et file de revue. L'utilisateur a confirmé la reprise le 5 novembre. Les exigences multi-services et IA local-first sont des extensions à incorporer pendant cette progression. Voir `docs/PASSATION_KIOSKO_PROMPT_1.2_2026-11-05.md`. Le chantier reste JAUNE.

### Progression du Prompt 1.2 — premier correctif — 5 novembre 2026

Le Prompt 1.2 est maintenant engagé. Le premier correctif traite les SMS candidats sans identifiant fournisseur : ils sont inclus dans la file d'activation et classés par rapport à la date de coupure avant tout contrôle de champs obligatoires. L'historique sans ID reste historique; le courant sans ID est en revue et hors comptabilité. Le consentement SMS dans l'interface précise qu'il n'autorise pas d'appel IA. Les tests Kotlin isolés de cette règle passent; le runtime Room/Android n'a pas encore été exécuté.

### Exécution complémentaire Prompt 1.2 — 7 novembre 2026

HEAD contrôlé : `6f5b3d5220a21614173f8b50bfa6710ef7840a1d`. La requête Room d'activation inclut les événements sans ID; la coupure est appliquée avant la complétude des champs. Les événements courants sans ID ou horodatage valide restent en revue et ne sont pas comptabilisés. La file de revue est consultable depuis l'interface et les commissions supérieures au montant sont refusées par le moteur OM. Les messages OTP/PIN/code secret sont exclus de la route IA.

Preuves ciblées : harnais Kotlin/JVM isolé **12 assertions PASS** et vérification des invariants sources GitHub **11/11 PASS**. Le harnais ne remplace pas JUnit. Le test Python de régression est ajouté mais non exécuté.

Limites : aucun Gradle système ou `gradlew` disponible; JUnit/Gradle, compilation Android/Room/KAPT, unittest complet, Deno, PostgreSQL et recette appareil non exécutés. Pas de CI, déploiement, migration Supabase distante ou fournisseur IA appelé. Le moteur multi-services reste non branché à Room. Prompt 1.2 **JAUNE**.

### Correctif MTN AXX après audit runtime — 7 novembre 2026

Révision contrôlée : `e8bdca7759adbf08852536b71dcaa1886e6710f3`. Le chemin d'activation envoie désormais les transactions `mtn_mobile_money` vers un finaliseur spécifique avant le parseur OrangeMoney. Les paiements marchand MTN confirmés restent non comptabilisés et en revue jusqu'au raccordement du float MTN; les statuts non confirmés sont préservés. Cela empêche l'exception due à `MERCHANT_PAYMENT` dans l'enum OrangeMoney et évite une écriture dans le mauvais portefeuille.

Validation ciblée : harnais Kotlin/JVM 15 assertions PASS; vérification source 12/12 PASS. Tests JUnit/Gradle et build Android non exécutés; aucun workflow CI, migration Supabase distante, déploiement, APK ou appel API fournisseur.
