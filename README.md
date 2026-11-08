# Kiosko

Famille de sept applications Android partageant un noyau commun et un backend Supabase.

## Socle commun

- **0.1 — Cadrage technique :** Kotlin/Compose, monorepo, sept applications, Room/WorkManager, identifiants Android, licences et distribution privée APK. Décisions : `docs/DECISIONS_TECHNIQUES_0.1.md`.
- **0.2 — Schéma partagé :** migrations additives horodatées, 21 tables nouvelles, trois tables historiques étendues, file `sync_queue`, dictionnaire et ressources FR/EN. Rejeu des migrations validé en CI locale PostgreSQL 17 ; le contrat pgTAP vérifie les SELECT authentifiés explicitement permis par les policies RLS.
- **0.3 — Sécurité/RLS :** 33 tables sous RLS, 35 policies, helpers privés, deux wrappers RPC invoker, portées organisation/point et récupération de paiement. Scénarios RLS rendus transactionnels pour appliquer SET LOCAL ROLE authenticated et les claims JWT ; résultat de visibilité à reconfirmer.
- **0.4–0.7 :** provisionnement administrateur, offline-first/synchronisation, notifications, WhatsApp préparé et briefings.
- **0.8–0.9 :** règles d'abonnement/paiement, thèmes, composants, langues et typographies Montserrat/Poppins/Nunito. Poppins est récupérée au build et vérifiée par empreinte Git amont ; le script Gradle est corrigé ; les huit modules utilisent compileSdk 36, requis par AndroidX Core 1.17.0. targetSdk reste 35 en attendant une recette des changements de comportement Android 16.
- **0.10–0.13 :** PWA admin/MFA, contrôles de signature/version APK au démarrage et en synchronisation, exports marqués, assistant local et page de téléchargement des sept applications. Le typage des payloads JSON de `admin-console` est renforcé ; vérification Deno terminée avec succès sur les 17 fonctions.

## Kiosko — Orange Money et trésorerie

- Le dépôt intègre un garde-fou serveur pour les messages SMS portant un identifiant de transaction déjà reçu : le doublon est rejeté, signalé par `DUPLICATE_TRANSACTION_ID_FRAUD` et marqué `count_for_balances=false`.
- La clé de déduplication est normalisée et limitée à l'organisation, au point de vente et à l'opérateur ; une répétition technique du même envoi conserve son UUID de synchronisation.
- Les règles métier de float OM, stock cash, commission et remontée commission sont consignées dans `docs/KIOSKO_ORANGE_MONEY_SMS_ACCOUNTING.md`.
- Le flux Kiosko local est raccordé : parseur conservateur, identification numéro + nom, classification directionnelle, stockage Room chiffré, import historique, réception SMS, ledger OM/cash/commission, outbox idempotente, recherche client et partage de reçu PDF. Le périmètre de parsing reste limité au gabarit OrangeMoney fourni.
- Garde-fou comptable ajouté : les transferts génériques n'alimentent jamais la commission ; le classificateur supprime la commission et le moteur rejette tout montant de commission positif sur un transfert. Tant qu'un annuaire fiable des points de vente n'est pas branché, ce traitement reste volontairement conservateur.

## Architecture et versions de référence

- Android natif Kotlin, Jetpack Compose, Room et WorkManager.
- Monorepo : `:app` (Kiosko), `:core:shared` et six modules `:apps:*`.
- Distribution privée directe par APK ; aucune release publique par défaut.
- Matrice de référence décidée en 0.1 : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26. Le workflow précédent utilisait Gradle 8.13 et Android API 35 ; la compatibilité finale de cette matrice reste à confirmer.
- Identifiants : `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`.

## État de validation

**Statut global : JAUNE — contrats Python 271/271, Deno 19/19 et recette Chromium admin verts ; build Android et PostgreSQL 17 encore en cours de confirmation.**

Validations GitHub Actions du 3 novembre 2026 :
- [Edge Functions — run 41623043983](https://github.com/KioskoERP/Kiosko/actions/runs/41623043983) : **SUCCÈS**. Deno 2.9.8 a contrôlé les 17 points d’entrée, sans erreur.
- [PostgreSQL 17 — run 41623050621](https://github.com/KioskoERP/Kiosko/actions/runs/41623050621) : migrations 0.2–0.11 **SUCCÈS** sur base locale éphémère ; pgTAP échoue sur le contrat 0.2 (grant SELECT authentifié voulu par la policy RLS mais refusé par le test) et sur 0.3 (SET LOCAL ROLE hors transaction). Ce lot corrige ces deux tests. Le lint n'a pas été atteint.
- [Android — run 41623039659](https://github.com/KioskoERP/Kiosko/actions/runs/41623039659) : le script Gradle est interprété et la compilation démarre ; l'échec vient d'AndroidX Core 1.17.0 qui exige compileSdk 36, alors que les modules étaient en 35. Ce lot met les huit modules et le workflow à API 36.

Les corrections sont poussées sur main ; elles ne sont pas encore prouvées par un nouveau run. Les APK temporaires CI ne sont pas publiés. Aucune migration n'a été appliquée à Supabase distant.
## Journal et règles

- Journal unique : `docs/EXECUTION_BASELINE.md`.
- Règles d'exécution : `ASSISTANT_EXECUTION_RULES.md`.
- Branche autorisée : `main` uniquement, aucune branche ni PR GitHub.
- Aucune CI, aucun déploiement Vercel, aucune publication APK ni mutation Supabase de production sans autorisation écrite spécifique.

## Additif Kiosko — ERP Orange Money (4 novembre 2026)

Le cahier PDF Kiosko est complété par l'additif versionné `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`. Il formalise la recherche et l'impression des reçus, l'import historique non comptabilisant, le rapprochement initial et la coupure comptable, l'identification par numéro + nom du compte, le profil multi-points de vente, les autorisations SMS et la confidentialité.

Les invariants financiers restent : OM, cash et commission séparés ; frais client sans impact comptable ; remontée commission = transfert interne commission vers OM ; aucun SMS historique, échoué, ambigu ou dupliqué ne modifie les soldes.

### Dernière preuve de validation

Les runs PostgreSQL 17 `41631473906`, Deno `41631473855` et Android `41631473853` ont réussi sur le parent `0b8edd5`. Le HEAD `b50e8f7` qui ajoute l'anti-doublon SMS est postérieur et marqué `[skip ci]` : ce garde-fou n'a pas encore ces preuves. Le statut de la tête actuelle reste **JAUNE**.

## Garde-fou anti-doublon — retour basé sur le reçu PostgreSQL (4 novembre 2026)
## Garde-fou anti-doublon — retour basé sur le reçu PostgreSQL (4 novembre 2026)

La réponse de `sync-batch` ne déduit plus la fraude du seul conflit `SERVER_RECORD_WINS`. Après la synchronisation, l'Edge Function consulte la RPC `kiosko_sms_duplicate_receipt_status` réservée à `service_role`, puis ne renvoie `DUPLICATE_TRANSACTION_ID_FRAUD` que si le reçu persistant porte réellement le statut `rejected`. La migration et le contrat pgTAP couvrent aussi les reprises idempotentes, la portée par point de vente et les données sensibles.

**À valider avant vert :** le nouveau contrat PostgreSQL, le type-check Deno et les sept builds Android doivent réussir sur le HEAD livré. Le statut actuel reste **JAUNE** ; les tests n'ont pas été exécutés dans cette correction.

## Correction du verrouillage de session — 4 novembre 2026

Le délai d'inactivité du shell Kiosko utilise maintenant `SystemClock.elapsedRealtime()` au lieu de l'horloge civile. Le marqueur d'activité est lié à `Settings.Global.BOOT_COUNT` : un redémarrage, un marqueur absent ou un retour du compteur monotone invalide la fenêtre et force le déverrouillage. Les anciennes valeurs enregistrées en temps civil ne sont pas réutilisées comme horodatages monotones.

Le shell vérifie ce marqueur chaque seconde et le calcul de l'avertissement utilise le même compteur monotone. Quatre tests JVM couvrent le même démarrage, le redémarrage, le retour du compteur et les métadonnées de démarrage manquantes. **Ces tests sont ajoutés mais non exécutés** ; aucune CI n'a été lancée. Le statut reste JAUNE jusqu'à l'exécution des tests et du build Android sur le HEAD courant.

## Fondations métier Kiosko ajoutées — 4 novembre 2026

- `KioskoAccountingEngine.kt` : calcul pur et sans mutation des trois comptes OM/cash/commission. Rejette l'historique, les statuts non confirmés, un source ID déjà posté, les valeurs invalides et les mouvements qui rendraient un compte négatif. Les frais client ne font pas partie de l'API ; la commission n'est ajoutée que si elle est fournie explicitement.
- `KioskoOutletSmsIdentityMatcher.kt` : identification du point de vente uniquement si le numéro ET le nom configurés correspondent au même émetteur ou bénéficiaire. Une correspondance partielle, contradictoire ou présente des deux côtés reste ambiguë.
- `KioskoOrangeMoneySmsParser.kt` : sender exact `OrangeMoney`, IDs `CI/CO/PP/MP`, format « Dépôt/Retrait/Transfert effectué par … to … », montant entier positif, frais client et commission distincts ; statut non confirmé ou format inconnu n'est pas comptabilisé.
- 27 tests JUnit sont écrits au total pour le verrouillage de session, les mouvements comptables, l'identité et le gabarit SMS. **Aucun de ces tests n'a été exécuté dans cette intervention** ; aucune CI n'a été déclenchée.
- Le parseur couvre uniquement le gabarit réellement fourni comme exemple. Aucun récepteur SMS, demande de consentement/permission, import historique, dépôt Room, transaction atomique de ledger, écran de recherche/reçu ou clôture journalière n'est encore livré. Le statut reste **JAUNE**.

## Classification opérationnelle des SMS — 4 novembre 2026

`KioskoOrangeMoneyClassificationResolver.kt` relie maintenant le libellé SMS à la correspondance d'identité : dépôt uniquement si le point de vente est l'émetteur, retrait uniquement s'il est le bénéficiaire ; transfert générique orienté selon le rôle. Une contradiction ou une identité partielle reste à vérifier. Les statuts échoué/annulé/en attente sont transmis comme statuts non comptabilisables. Sept tests supplémentaires sont écrits pour ces règles. Le total atteint **34 tests JUnit écrits, 0 exécuté**.

## Raccordement du flux OrangeMoney local — 5 novembre 2026

- Room chiffrée : base locale portée à la version 7 avec migrations 4→5 (transactions/ledger/settings), 5→6 (état de synchronisation outbox) et 6→7 (fin d'import historique).
- Configuration : numéro commercial + nom de compte, consentement explicite, contrôle des rôles de gestion pour le paramétrage et l'ouverture comptable. L'identité commerciale est verrouillée après activation.
- Import : lecture historique Android par `Telephony.Sms`, expéditeur strict `OrangeMoney`, conservation de l'identifiant de ligne Android pour éviter de compter deux fois le même message à l'import et à la réception directe.
- Réception : `KioskoSmsBroadcastReceiver` et permissions SMS déclarés uniquement dans l'APK Kiosko. Le corps brut reste en mémoire et n'est jamais persisté ou envoyé au serveur.
- Comptabilité : source SMS, écritures signées OM/cash/commission et opération outbox sont écrites dans la même transaction Room. Les frais client restent hors ledger ; les historiques/non confirmés/ambigus/doublons ne postent pas.
- Sécurité : le consentement SMS est révocable et sa révocation est recontrôlée à l'intérieur de la transaction d'import/réception. Le rattrapage des messages manqués est proposé après réautorisation aux rôles de gestion.
- Interface Kiosko : soldes, recherche par numéro client, détail et partage/impression du reçu PDF.

**Validation actuelle : JAUNE.** 40 tests JUnit sont présents dans le dépôt mais aucun n'a été exécuté ; build Android, migrations Room sur appareil et workflows CI non exécutés. Le parser ne couvre qu'un seul modèle de SMS fourni. Les clôtures journalières, ajustements tardifs avec justificatifs, rapports mensuels, hiérarchie parent/enfant, ledger typé et agrégats serveur, synchronisation descendante multi-appareils, et signature cryptographique des reçus restent ouverts. Les anciens succès CI sur des commits parents ne certifient pas ce HEAD.

## Prompt 1.1 — correctif parseur OrangeMoney (5 novembre 2026)

- Protection : les SMS OrangeMoney contenant OTP/PIN ou un code personnel de vérification sont ignorés avant persistance ; ils ne peuvent créer ni transaction à vérifier, ni mouvement, ni outbox, ni reçu.
- Extraction : le Nouveau Solde du modèle confirmé est conservé exactement en XAF décimal (balance_after_xaf) et restitué sur le reçu. Il reste informatif, sans effet sur les trois soldes comptables.
- Room passe en version 8 via migration additive 7→8 ; le parseur passe en version 2 ; trois tests JUnit source sont ajoutés (45 sources au total selon l'inventaire précédent).
- Vérification ciblée locale kotlinc : PASS sur la fixture fournie, l'extraction du solde, les filtres OTP/PIN, le rejet du solde mal formé et l'expéditeur exact. Les tests JUnit/Gradle et le build Android ne sont pas exécutés. Aucune CI, migration Supabase, publication APK ou déploiement n'a eu lieu.
- Le format confirmé reste le seul gabarit automatiquement analysé ; autres variantes et date métier restent ouvertes. Statut global Kiosko : JAUNE.


## Couverture multi-services SMS — audit du 5 novembre 2026

- Catalogue métier élargi : Orange Money, MTN MoMo/MobileMoney, Wave, Camtel, crédit/eRecharge, forfaits Internet Orange/MTN, Nexttel, Yoomee, ENEO, Camwater, Canal+, StarTimes, DStv, Express Union, Western Union, MoneyGram, frais scolaires/concours, transport, assurances, paiements internationaux, taxes et Autre service.
- Expéditeurs exacts confirmés par le porteur uniquement : `OrangeMoney` et `MobileMoney`. Les autres services sont identifiés par indices de contenu/nom, pas par des expéditeurs officiels inventés.
- Parseurs locaux métier : Orange Money (un format confirmé) et MTN (le paiement marchand AXX fourni le 5 novembre). Les autres services sont détectés et gardés en revue jusqu'à existence de gabarits réels et de règles de soldes validées.
- SMS MTN AXX : 2 550 XAF vers Station AXX Nkolbisson; le solde 43 XAF est celui du portefeuille payeur, pas le float du Point de vente. La transaction est identifiée, mais reste hors comptabilisation tant que le compte float MTN distinct n'existe pas.
- Le moteur comptable actuel reste limité à OM_FLOAT, CASH_STOCK et COMMISSION. Les floats MTN/Wave/Camtel, stocks de crédit/SIM et avoirs Canal+/ENEO/Camwater/autres services restent à ajouter.
- Routage IA local-first, client Android et passerelle Edge Function prévus pour Gemini, Groq et OpenRouter. Pas de clé API, aucun appel payant, aucune fonction déployée. Le flux Android ne déclenche pas encore automatiquement les appels IA.
- La table existante `parser_rules` permet la lecture RLS des règles Kiosko actives; le client Android dispose d'une méthode de lecture. Le pipeline de publication/test automatique et l'interpréteur local de règles partagées restent à terminer.

Voir `docs/KIOSKO_SMS_SERVICES_AUDIT.md` pour la matrice exhaustive et les écarts. **Statut global : JAUNE, non vert** — les parseurs, comptes et tests de service manquent encore pour plusieurs familles.

- Complément du 5 novembre : une proposition IA dont la confiance est ≥ 0,90 et qui contient au moins deux marqueurs est enregistrée automatiquement dans `public.parser_rules` comme candidat `enabled=false`, sans SMS brut, identifiant de client ni OTP/PIN. Les doublons de propositions sont identifiés par empreinte. Ce candidat ne devient pas encore une règle active: tests de régression, promotion et interpréteur local restent à implémenter.
- La passerelle est limitée aux utilisateurs possédant un accès actif à Kiosko. Aucune fonction n'est déployée et les secrets fournisseurs ne sont pas configurés.

## Mise à jour du chantier SMS multi-services — 5 novembre 2026

Révision de code vérifiée avant cette mise à jour documentaire : `f03b1b55bdcae222090653a923a473728911cdda`.

- Le moteur Kotlin multi-services dispose maintenant de comptes séparés par réseau et par service. Il prend aussi en charge l'opération `MERCHANT_PAYMENT_RECEIVED`, qui crédite uniquement le float du réseau destinataire (pas la caisse ni le compte commission).
- Les écritures rejettent les commissions inattendues sur les mouvements de float, les transferts inter-réseaux et les achats de stocks; les commissions supérieures au montant de l'opération sont rejetées. Les soldes ne sont pas modifiés lors d'un rejet.
- Le masquage avant IA couvre désormais les numéros longs, noms en majuscules et noms composés, références CI/CO/PP/MP, références alphanumériques, e-mails et identité du point de vente. Les montants et marqueurs XAF/FCFA restent exploitables. Cette protection heuristique réduit les données exposées, mais ne garantit pas à elle seule l'absence de toute donnée personnelle.
- Des tests JUnit ont été ajoutés pour ces règles. Un harnais Kotlin isolé exécuté localement a passé les scénarios de réception MTN et de masquage; la suite JUnit/Gradle complète et le build Android n'ont pas été exécutés.
- **Non intégré à ce stade :** le moteur multi-services n'est pas encore relié au stockage Room ni au flux de synchronisation/comptabilisation. Le client Gemini/Groq/OpenRouter n'est toujours pas appelé automatiquement depuis le récepteur/importeur SMS. Aucun consentement IA distinct n'est encore configuré. Aucun secret fournisseur, appel API ou déploiement n'a été effectué.

**Statut : JAUNE.** Cette mise à jour améliore le moteur et la minimisation des données; elle ne constitue pas la livraison du pipeline multi-services ni l'activation des fournisseurs IA.

- Complément du 5 novembre : tests de routage local-first ajoutés. Les SMS OrangeMoney au gabarit local confirmé et les empreintes en cache suivent le chemin local; les formats inconnus sont seulement marqués candidats. Aucun appel Gemini/Groq/OpenRouter n'est activé. La passation de continuité est `docs/PASSATION_KIOSKO_PROMPT_1.2_2026-11-05.md`; **Prompt 1.2 est la prochaine tranche**.

### Prompt 1.2 — premières corrections sur la file d'activation — 5 novembre 2026

Révision de code : `b19b5e45aa1f9834e1e8e61796865e729a0ced86`.

- La file Room d'activation inclut maintenant les SMS candidats sans ID fournisseur. Le classement temporel intervient avant l'exigence de champs transactionnels : les messages antérieurs à la coupure deviennent `HISTORICAL` même sans ID; les messages à partir de la coupure restent `NEEDS_REVIEW` tant qu'ils n'ont pas d'informations suffisantes. Aucun ID fictif n'est créé.
- Tests source ajoutés pour la coupure exacte, l'historique sans ID et l'absence de comptabilisation par défaut.
- Le formulaire SMS distingue maintenant les candidats multi-services de l'identité OrangeMoney. Le consentement SMS précise explicitement qu'il ne donne pas l'autorisation d'envoyer le contenu à une IA.
- Les entrées sans ID restent locales et ne sont pas encore synchronisées; l'envoi structuré exige toujours un ID transactionnel.

### Prompt 1.2 — cohérence comptable et file de revue — 7 novembre 2026

Révision de code contrôlée : `6f5b3d5220a21614173f8b50bfa6710ef7840a1d`.

- La file d'activation Room n'exclut plus les événements sans ID fournisseur. La date de coupure est vérifiée avant la complétude des champs : SMS antérieur → historique, SMS courant sans données suffisantes → revue, sans ID fabriqué.
- Les dates événement/ouverture nulles ou invalides restent en revue. Les soldes d'ouverture OM/cash/commission restent validés comme non négatifs et immuables après création.
- Le moteur OM rejette maintenant une commission négative ou supérieure au montant de la transaction; aucun solde n'est modifié sur rejet.
- La file des opérations non comptabilisées est exposée dans DAO/repository et affichée dans l'écran Kiosko, avec actualisation même lorsqu'elle est vide. Elle couvre les événements en attente, à vérifier, échoués, annulés et doublons.
- Les SMS marqués OTP/PIN/code secret sont redirigés vers une revue manuelle, pas vers la route IA. Le consentement de lecture SMS ne vaut pas consentement de transfert vers un fournisseur.
- Un test de contrat Python couvre ces invariants. Un harnais Kotlin/JVM ciblé a compilé et passé 12 assertions; une vérification automatisée de 11 invariants dans les fichiers GitHub a également passé.

**Statut : JAUNE.** JUnit/Gradle, compilation Android/Room/KAPT, PostgreSQL/Deno et recette sur téléphone restent non exécutés. Le ledger multi-services demeure non branché au repository Room et l'appel Gemini/Groq/OpenRouter n'est pas connecté au récepteur SMS.

### Correctif de finalisation MTN AXX — 7 novembre 2026

Révision contrôlée : `e8bdca7759adbf08852536b71dcaa1886e6710f3`.

- Un défaut de dispatch a été corrigé : les SMS MTN AXX n'entrent plus dans le finaliseur OrangeMoney (leurs types d'opération sont incompatibles).
- Le finaliseur MTN utilise une politique séparée. Un paiement marchand confirmé avec identité exacte reste en revue sous `MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED`; une identité ambiguë/non concordante reste en revue; un statut échoué/en attente/annulé est conservé sans mouvement comptable.
- Aucun paiement MTN n'est assimilé à un dépôt ou retrait OM. Le mouvement vers le float MTN n'est pas encore activé dans Room, en attente d'ouverture de compte MTN/service.
- Test JUnit source ajouté pour les décisions du finaliseur MTN; contrat Python statique enrichi.
- Harnais Kotlin/JVM ciblé : **15 assertions PASS**; vérification source GitHub : **12/12 invariants PASS**. Ces résultats ne remplacent pas Gradle/JUnit/Android.

**Statut global : JAUNE.** Le ledger multi-services reste non raccordé à Room; aucune API IA distante n'est appelée.


## Campagne Prompt 00 — 8 novembre 2026

Voir le [rapport de validation Prompt 00](docs/VALIDATION_PROMPT_00_2026-11-08.md) : contrats Python **271/271 PASS**, Deno **19/19 PASS**, parcours Playwright admin **PASS**. Le build des sept applications Android et le replay PostgreSQL 17/pgTAP/lint restent en cours de verdict au dernier contrôle. Le parcours web utilise un backend simulé ; aucune recette Android sur appareil ni authentification Supabase réelle n'est revendiquée.


### Mise à jour des validations — 8 novembre 2026

- [PostgreSQL 17 — run 42490187970](https://github.com/KioskoERP/Kiosko/actions/runs/42490187970) : **PASS** — stack locale, rejeu complet des migrations, `supabase db reset`, pgTAP (`All tests successful`) et `supabase db lint --level error`.
- [Deno — run 42489800141](https://github.com/KioskoERP/Kiosko/actions/runs/42489800141) : **PASS**, 19/19 entrypoints.
- [Admin navigateur — run 42489868405](https://github.com/KioskoERP/Kiosko/actions/runs/42489868405) : **PASS** avec backend simulé.
- [Android — run 42490651655](https://github.com/KioskoERP/Kiosko/actions/runs/42490651655) : relance en cours après correction du test d'identité SMS ; verdict de compilation/JUnit/signature encore attendu.

Le premier Android run a exécuté 77 tests et échoué sur un scénario qui comparait des horodatages différents. Le test a été corrigé pour vérifier le même horodatage fournisseur avec des appareils et IDs Android différents. Le build Android n'est pas déclaré vert avant que le nouveau job termine.


### Résultat des recettes approfondies — 8 novembre 2026

Les workflows courants PostgreSQL 17/Python/pgTAP/lint, Deno 19/19 et Playwright admin simulé sont verts ; le build/test/signature des sept applications est vert sur source Android équivalente. Cela **ne certifie pas** les parcours métier Kiosko : l'intégration ledger multi-services, clôtures/ajustements et hiérarchie parent-enfant restent incomplètes ; le projet Supabase distant ne déploie que 10 des 19 Edge Functions ; Auth/MFA réelle et appareils physiques non testés. Le verdict métier reste **JAUNE**. Voir [le rapport de recettes](docs/VALIDATION_PROMPT_00_2026-11-08.md).
