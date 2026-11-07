# Audit de couverture SMS et des soldes par service — Kiosko

Date: 5 novembre 2026
Branche: main
Objet: inventaire exhaustif des familles de services documentées, de la détection et du code actuellement raccordé.

## 1. Résultat général

Le code contient désormais un catalogue commun de familles de services et de natures d'opérations. Ce catalogue ne doit pas être confondu avec un parseur de production: deux formats réels seulement ont un parseur local dédié à ce stade:
- Orange Money: un format de transaction fourni et validé précédemment.
- MTN Mobile Money: un format de paiement marchand fourni par l'utilisateur le 5 novembre 2026.

Les autres familles sont reconnues par des indices textuels/expéditeur et dirigées vers la revue ou le secours IA. Aucun expéditeur officiel autre que `OrangeMoney` et `MobileMoney` n'a été confirmé par le porteur. Les indices `ENEO`, `Camwater`, `Canal`, `Wave`, etc. ne sont donc pas déclarés comme expéditeurs officiels.

## 2. Matrice exhaustive des familles de services

| Famille | Catalogue / détection | Parseur local avec fixture réelle | Comptabilité dédiée dans le ledger |
|---|---|---|---|
| Orange Money | Oui; expéditeur exact `OrangeMoney` | Partiel: un format confirmé | Partiel: OM float, cash, commission |
| MTN MoMo / Mobile Money | Oui; expéditeur exact `MobileMoney` | Partiel: paiement marchand AXX fourni | Non: float MTN distinct absent; paiement AXX gardé en revue |
| Wave | Oui; famille détectable par indice | Non; corpus réel requis | Non |
| Crédit / eRecharge Orange | Oui; famille/opérations au catalogue | Non | Non: stock crédit absent |
| Crédit / eRecharge MTN | Oui; famille/opérations au catalogue | Non, hors format MTN paiement marchand | Non: stock crédit absent |
| Forfaits Internet Orange / MTN | Oui | Non | Non: stock/service distinct absent |
| Camtel | Oui | Non | Non |
| Nexttel / Yoomee | Oui | Non | Non |
| ENEO | Oui; nom/termes peuvent identifier le service | Non; aucun format ni expéditeur officiel confirmé | Non: compte/stock ENEO absent |
| Camwater | Oui; nom/termes peuvent identifier le service | Non; aucun format ni expéditeur officiel confirmé | Non: compte/stock Camwater absent |
| Canal+ | Oui | Non; aucun gabarit réel confirmé | Non: compte Canal+ absent |
| StarTimes / DStv | Oui | Non | Non |
| Express Union | Oui | Non | Non |
| Western Union / MoneyGram | Oui | Non | Non |
| Frais scolaires | Oui | Non | Non |
| Frais de concours / examens | Oui | Non | Non |
| Billets de transport | Oui | Non | Non |
| Assurances | Oui | Non | Non |
| Paiements internationaux | Oui | Non | Non |
| Impôts / paiements administratifs | Oui | Non | Non |
| Autre service | Catégorie générique prévue | Non | Non: solde/commission propres à configurer |

La couverture du catalogue suit les familles présentes dans les règles métier consolidées et les prompts: Mobile Money, crédit et Good Deal, Camtel, Canal+, ENEO, Camwater, StarTimes, DStv, forfaits Internet, Nexttel, Yoomee, Express Union, transferts inter-réseaux, Western Union, MoneyGram, frais scolaires/concours, transport, assurances, paiements internationaux, impôts/administratif et « Autre service ».

## 3. Natures d'opérations prévues

Le catalogue commun inclut:
- Dépôts et retraits clients.
- Transferts envoyés/reçus, C2C entre points et transferts inter-réseaux.
- Approvisionnement et déstockage de float.
- Transfert/remontée de commissions.
- Achat et vente de crédit, eRecharge, Good Deal et forfaits Internet.
- Paiement marchand.
- Achat/vente de cartes SIM et stock SIM.
- Identification/reconduction (prestation et montant uniquement).
- Service OTP: enregistrer prestation et montant seulement; jamais lire, conserver, afficher ni transmettre le code OTP.
- Paiement de facture électrique ENEO, d'eau Camwater, réabonnement TV Canal+/StarTimes/DStv.
- Remises/transferts Express Union, Western Union et MoneyGram.
- Frais scolaires, concours/examens, billets de transport, assurance, impôts et paiement administratif.
- Échec, annulation, attente, solde et ajustement de stock.

## 4. Audit des avoirs, floats et stocks

### Présent dans le moteur comptable actuel
`KioskoAccountingEngine.kt` expose seulement trois comptes:
- `OM_FLOAT`
- `CASH_STOCK`
- `COMMISSION`

Les mouvements intégrés couvrent dépôt, retrait, transfert entrant/sortant et remontée de commission. Les frais client sont absents du moteur et restent informatifs.

### Absences à corriger avant comptabilisation multi-service
- Float MTN MoMo.
- Float Wave et autres réseaux paramétrables.
- Float Camtel/Express Union/autres opérateurs, selon les services effectivement exploités.
- Stock de crédit séparé par réseau et opérateur (Orange, MTN, Camtel, Nexttel, Yoomee).
- Stock et bénéfice des cartes SIM par réseau.
- Comptes/avoirs propres à Canal+, ENEO, Camwater, StarTimes, DStv et autres services.
- Marges/commissions eRecharge et Good Deal.
- Comptes de contrepartie des paiements marchands, factures et transferts entre comptes.
- Journal d'unités non-XAF si le fournisseur crédite des unités, coupons ou volumes; ne pas additionner ces unités aux montants XAF.
- Le compte 43 XAF figurant dans le SMS MTN AXX est le solde du portefeuille payeur. Il n'est pas le solde MTN du Point de vente AXX et n'est pas utilisé comme tel.

Il faut ajouter un modèle de ledger par réseau/service, sans créer de float par numéro de SIM: deux numéros d'un même réseau alimentent le même float réseau. Les stocks commerciaux (crédit, SIM, autres prestations) restent séparés du float et de la caisse.

## 5. Comportement de traitement actuel

- Le récepteur Android et l'import historique acceptent maintenant les SMS candidats des familles catalogue, au lieu de filtrer exclusivement Orange Money.
- Les formats Orange Money inconnus, MTN inconnus, et les autres services sont conservés localement en revue lorsqu'ils ne sont pas reconnus. Aucun contenu brut n'est ajouté au payload structuré.
- Le parseur MTN fourni crée une transaction reconnue « paiement marchand » lorsque le nom ET le numéro du Point de vente concordent; l'écriture comptable reste bloquée dans l'attente d'un ledger MTN dédié. Le fixture AXX est compilé et testé dans un harnais Kotlin ciblé local: PASS.
- Les formats génériques en revue n'ont pas encore de voie de synchronisation serveur lorsqu'aucun identifiant transactionnel fiable n'est disponible; leur visibilité multi-appareils/compte mère n'est donc pas certifiée.
- Les exemples et noms d'expéditeur non confirmés ne sont pas inventés; ils sont détectés par contenu et restent soumis à revue.

## 6. IA et catalogue de règles partagé

- Le catalogue mobile local et le contrat fournisseur couvrent Gemini, Groq et OpenRouter.
- La passerelle Edge Function `sms-intelligence` vérifie l'authentification et le consentement IA, reçoit du texte anonymisé, valide le JSON de réponse et renvoie `auto_post_allowed=false`.
- Les clés API sont des secrets backend qui ne figurent pas dans les APK.
- La table existante `public.parser_rules` est protégée par RLS et expose les règles actives aux abonnés actifs Kiosko; le client Android a un chemin de lecture des règles actives.
- La passerelle enregistre désormais automatiquement les propositions IA suffisamment structurées comme candidats anonymisés dans `public.parser_rules` avec `enabled=false`; les doublons de proposition sont évités par empreinte. Les applications peuvent lire les règles actives via RLS, et le client Android expose cette lecture. La promotion automatique, les tests de régression des règles partagées, leur interpréteur local et leur diffusion effective dans les parseurs restent à terminer. Un candidat n'est pas encore une règle opérationnelle.
- L'appel IA n'est pas encore branché au flux de réception/import Android; la fonction Edge n'est pas déployée et aucune clé n'est configurée. Aucun appel payant n'a été effectué.

## 7. Tests et état de validation

Des sources de tests sont ajoutées pour le parseur MTN et le catalogue de services. Les tests JUnit/Gradle, build Android, validations PostgreSQL/Deno et essais sur appareil ne sont pas exécutés dans cette tranche. Aucun workflow CI, aucune migration distante et aucun déploiement n'ont été déclenchés.

**Statut: JAUNE.** Le catalogue est élargi, le récepteur reconnaît davantage de familles et le parseur traite le format MTN AXX fourni. Le support complet de tous les services exige encore les formats SMS réels, un ledger réseau/service, la synchronisation des candidats sans ID, le pipeline de règles partagées et les tests locaux requis.

## Addendum — contrôle de code du 5 novembre 2026

Révision contrôlée sur `main` : `f03b1b55bdcae222090653a923a473728911cdda`.

### Progrès
- Le moteur `KioskoMultiServiceAccountingEngine` possède une opération `MERCHANT_PAYMENT_RECEIVED` qui crédite le float du réseau MTN sans incrémenter le stock cash ni le compte commission.
- Les commissions inattendues ou incohérentes sont maintenant rejetées pour les opérations de float, réapprovisionnement/déstockage de services, achats de stock, transferts inter-réseaux et commissions supérieures au montant.
- Le redactor couvre les numéros, noms composés ou en majuscules, identifiants CI/CO/PP/MP, références alphanumériques et e-mails; les placeholders ne sont pas altérés par les règles suivantes.
- Les tests JUnit couvrent la réception marchand MTN, les rejets de commissions et les données personnelles avant IA. Un harnais Kotlin ciblé a passé localement; ce résultat n'est pas une validation Gradle.

### Limites toujours confirmées
- Le moteur multi-services reste un composant pur Kotlin : aucune écriture Room ni calcul de solde courant multi-compte n'en dépend encore.
- Le parseur MTN AXX reste classé en revue dans le repository; la nouvelle opération de ledger n'est pas encore appelée par le flux SMS.
- `KioskoSmsAiRoutingPolicy` produit une décision locale `CallAi`, mais le repository n'appelle pas `KioskoSmsIntelligenceApiClient`. Les SMS connus localement évitent l'IA; les formats inconnus peuvent être désignés comme candidats à analyse, sans appel réel.
- Aucun consentement IA distinct n'est encore enregistré dans les paramètres; le consentement SMS ne vaut pas consentement d'envoi du contenu à un fournisseur.
- Aucun modèle/API n'est configuré, aucun secret fournisseur n'est défini, aucun appel distant n'a eu lieu. Les noms des autres expéditeurs/services ne sont pas considérés comme officiels sans SMS réels vérifiés.
- Les candidats IA de règles restent désactivés; pas d'activation automatique, pas d'interpréteur de règles partagées ni de synchronisation garantie pour les messages sans identifiant.

**Statut : JAUNE.** Les familles ENEO, Camwater, Canal+, StarTimes, DStv, Express Union, Western Union, MoneyGram, vente de crédit/eRecharge/forfaits, assurances et paiements scolaires/administratifs existent au catalogue, mais ne sont pas toutes parseurs ni comptabilisables de bout en bout.

### Routage local-first testé — 5 novembre 2026
- Tests sources ajoutés pour vérifier qu'un gabarit OrangeMoney connu ne demande pas l'IA, qu'un format inconnu devient seulement un candidat `CallAi`, qu'une empreinte en cache rétablit le chemin local et qu'un message sans signal opérationnel est ignoré.
- Ces tests couvrent la politique de routage, pas l'exécution d'une requête réseau. Le repository ne déclenche pas encore `KioskoSmsIntelligenceApiClient`; aucune lecture IA de tous les SMS n'a lieu.

## Prompt 1.2 — historique sans ID et consentement explicite — 5 novembre 2026

- Les SMS candidats sans ID fournisseur étaient exclus de la file `pendingActivationTransactions`. La requête Room les inclut maintenant; le nouveau `KioskoSmsActivationPolicy` applique la coupure comptable avant la validation des champs.
- Import antérieur à l'ouverture, même sans ID → `HISTORICAL`; événement à partir de l'ouverture sans ID/champs suffisants → `NEEDS_REVIEW`; aucune écriture de ledger automatique.
- Les événements sans ID restent non synchronisés à ce stade. Ils ne reçoivent pas de faux numéro fournisseur.
- L'écran explique maintenant que l'import accepte les candidats détectés par le catalogue, que les identités autres qu'OrangeMoney restent à configurer et que le consentement SMS n'est pas un consentement IA.

## Addendum — file de revue et contrôles Prompt 1.2 — 7 novembre 2026

- Les SMS sans ID fournisseur sont désormais inclus dans la file d'activation et classés selon la date de coupure avant vérification des champs. Un horodatage nul/invalide, ou un SMS courant incomplet, reste en revue; l'historique antérieur à la coupure est conservé comme historique.
- Le DAO expose une file de revue comprenant attentes d'activation/classification, `NEEDS_REVIEW`, `FAILED`, `CANCELLED`, `PENDING` et `DUPLICATE_FRAUD`. L'écran Kiosko permet de consulter et rafraîchir cette file, y compris quand elle est vide.
- Le moteur comptable historique OM rejette une commission supérieure au montant de l'opération. Frais client hors API comptable et transferts sans commission restent inchangés.
- Le redactor marque explicitement les messages OTP/PIN/code secret et le routeur retourne `RequiresManualReview`; ce cas ne passe pas par `CallAi`.
- Le résultat générique `IGNORED_NON_SERVICE` remplace l'ancien libellé spécifique OrangeMoney.
- Contrat source ajouté dans `local-schema/tests/test_kiosko_prompt12_accounting_review.py`. Harnais Kotlin/JVM ciblé : 12 assertions PASS; contrôle source GitHub : 11 assertions PASS.

Le statut reste **JAUNE** : pas d'exécution JUnit/Gradle, build Android/Room, Deno, PostgreSQL ou appareil; ledger multi-services non intégré à Room et aucun fournisseur IA effectivement appelé.

## Correctif de sécurité d'activation MTN AXX — 7 novembre 2026

- Le finaliseur initial réutilisait `parsedFrom()` OrangeMoney pour toute transaction avec des champs structurés. Sur un SMS MTN AXX `MERCHANT_PAYMENT`, cela pouvait lever une exception car l'enum OrangeMoney ne contient que Dépôt, Retrait et Transfert.
- Le repository effectue maintenant un dispatch fournisseur : `mtn_mobile_money` appelle `finalizeMtnPendingTransaction` avant toute conversion OrangeMoney.
- Les paiements AXX confirmés dont l'identité correspond au point de vente restent en revue (`MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED`) jusqu'à la mise en place du compte float MTN et de ses soldes d'ouverture. L'identité non concordante reste en revue; les statuts FAILED/PENDING/CANCELLED sont conservés hors ledger.
- Le test `KioskoMtnFinalizationPolicyTest` et le contrat Python couvrent la règle. Harnais Kotlin/JVM ciblé : 15 assertions PASS; audit des sources GitHub : 12 assertions PASS.

Ce correctif évite un crash et tout mauvais classement comptable; il **n'active pas encore** les écritures MTN.
