# Kiosko — règles Orange Money, SMS et trésorerie

## Périmètre des soldes

Kiosko suit trois comptes distincts :
- **Solde OM (float électronique)** : approvisionnements et déstockages Orange Money.
- **Stock cash** : espèces physiquement détenues par le kiosque.
- **Solde commission** : commissions acquises, suivies séparément du solde OM.

Les frais facturés au client sont une information de transaction. Ils ne sont jamais ajoutés ni soustraits au solde OM, au stock cash ou au compte commission.

## Mouvements par opération

| Opération | Approvisionnement OM | Déstockage OM | Stock cash | Solde commission |
|---|---:|---:|---|---|
| Dépôt client | 0 | Montant | Augmente du montant | Augmente de la commission réellement acquise, si fournie |
| Retrait client | Montant | 0 | Diminue du montant | Augmente de la commission réellement acquise, si fournie |
| Transfert reçu | Montant | 0 | Inchangé | Aucun mouvement |
| Transfert envoyé | 0 | Montant | Inchangé | Aucun mouvement |
| Remontée commission | Montant | 0 | Inchangé | Diminue du même montant |
| Frais client | 0 | 0 | Aucun mouvement | Aucun mouvement |

Une remontée commission est un transfert interne : débit du compte commission et crédit du solde OM du même montant. Elle ne constitue pas une commission nouvellement acquise.

Les transferts génériques reconnus par le parseur ne créditent jamais le compte commission. Le code ne dispose pas encore d'un annuaire exhaustif des points de vente permettant de prouver que la contrepartie est un client plutôt qu'un autre point de vente ; le traitement est donc conservateur et bloque toute commission sur ces transferts tant que la contrepartie n'est pas qualifiée.

## Identité des transactions SMS

Pour un enregistrement sms_transaction, la clé canonique est :

sms:<provider_code normalisé>:<transaction_id normalisé>

Chaque SMS distinct doit porter son propre UUID d'opération de synchronisation. Un nouvel essai de synchronisation du même SMS réutilise son UUID, afin de rester une simple répétition technique et non un nouveau message.

## Deux messages portant le même ID de transaction

- Le premier message validé crée l'enregistrement source immuable.
- Tout nouvel événement SMS avec le même opérateur, le même ID de transaction, la même organisation et le même point de vente est rejeté.
- Le doublon crée une alerte DUPLICATE_TRANSACTION_ID, marquée comme fraude à examiner.
- La réponse de synchronisation renvoie DUPLICATE_TRANSACTION_ID_FRAUD, fraud_flag=true et count_for_balances=false.
- Le deuxième message ne crée aucun nouvel enregistrement transactionnel canonique et ne génère aucun mouvement comptable.
- Le corps brut du SMS, les PIN et les OTP ne sont jamais enregistrés dans cette alerte.

La portée est limitée au même opérateur et au même point de vente. Deux kiosques indépendants ne doivent pas se signaler mutuellement comme fraude pour un même identifiant reçu dans des contextes distincts.

## État d'implémentation actuel — 5 novembre 2026

Le garde-fou anti-doublon serveur est complété par une première tranche Android locale :

- Entités/DAO Room pour la configuration du point de vente, l'ouverture, les transactions SMS et le ledger.
- Migrations Room 4→5→6→7 et raccordement à la base locale chiffrée existante.
- Import historique depuis `Telephony.Sms`, récepteur de nouveaux SMS, exact sender `OrangeMoney`, consentement persistant et révocable, permissions Android demandées uniquement après consentement.
- Identité d'événement par organisation/point de vente/appareil ; réutilisation de l'ID de ligne Android pour aligner import et réception directe sur un même appareil.
- Source SMS, mouvements du ledger et outbox insérés dans la même transaction Room ; seul le payload métier structuré est synchronisé.
- Ouverture comptable unique après import, rapprochement et confirmation des trois soldes.
- UI de paramétrage, soldes, recherche par numéro client et partage/impression du reçu PDF.

**Limites importantes :**
- Le parseur ne couvre que le seul gabarit réellement fourni et confirmé dans les échanges ; les autres formats client/POS ne doivent pas être supposés pris en charge.
- Le timestamp de transaction utilisé par cette tranche est actuellement la date de réception/import du SMS, pas une date métier extraite de façon fiable pour tous les formats.
- Les écritures et soldes sont calculés localement. Le serveur conserve les événements dans l'enveloppe générique `sync_documents`, mais aucune table ledger typée ni agrégat serveur n'a été ajouté.
- Il n'existe pas encore de synchronisation descendante du ledger spécialisé vers un second appareil ; le rapprochement multi-terminal n'est donc pas certifié.
- Les clôtures journalières, ajustements post-clôture avec justificatifs, rapports mensuels, hiérarchie parent/enfant, formats SMS additionnels et signature cryptographique des reçus restent à implémenter.
- Le reçu actuel est un PDF partageable avec les métadonnées de provenance du writer commun, pas une signature cryptographique vérifiable.

42 tests JUnit sont présents dans les sources mais non exécutés. Aucun build Gradle/Android, test Room sur appareil ou workflow CI n'a été lancé sur le HEAD courant ; ne pas déclarer le flux vert avant ces validations.

## Extension du périmètre par l'additif n° 1

Le cahier des charges métier complet est versionné dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`. Il précise notamment l'identification du point de vente par concordance simultanée du numéro Orange Money et du nom de compte, la mise en vérification des cas ambigus, l'import historique sans impact sur les soldes, le rapprochement et la coupure comptable, la recherche/reçu, le profil multi-points de vente et le parcours d'autorisation SMS.

Règle de classification renforcée : le numéro configuré seul ou le nom configuré seul ne suffit pas à autoriser un post automatique. Les deux doivent être cohérents. Une discordance produit un statut à vérifier et aucune écriture.

Le corps brut des SMS reste local au traitement et n'est pas synchronisé ; les champs comptables structurés nécessaires sont seuls conservés/synchronisés. Les opérations historiques restent hors ledger ; les trois soldes d'ouverture sont renseignés et rapprochés séparément.

## État de code — 4 novembre 2026

Les briques suivantes ont été ajoutées dans le noyau Kotlin partagé :

- `core/shared/src/main/java/com/naxa/core/accounting/KioskoAccountingEngine.kt` calcule des mouvements signés pour OM, cash et commission à partir d'une opération déjà qualifiée. Il ne lit pas les SMS et ne persiste pas lui-même les écritures. Le caller doit fournir explicitement les IDs source déjà postés, puis stocker source + entrées de ledger de façon atomique.
- `core/shared/src/main/java/com/naxa/core/sms/KioskoOutletSmsIdentityMatcher.kt` reconnait l'identité du point de vente par concordance du numéro et du nom sur une seule partie du message. Un seul attribut correspondant reste ambigu.
- `core/shared/src/main/java/com/naxa/core/sms/KioskoOrangeMoneySmsParser.kt` traite uniquement le gabarit « Dépôt/Retrait/Transfert effectué par … to … » fourni dans les échanges, depuis le sender exact `OrangeMoney`. Il extrait l'ID CI/CO/PP/MP, le montant entier positif, les frais client et la commission dans des champs différents. Les formats inconnus restent à vérifier.

Les tests JUnit source associés couvrent les règles, mais **n'ont pas été exécutés**. Aucun SMS receiver/importeur, permission, stockage Room, raccordement parser→matcher→ledger, transaction DB atomique, listing ou écran de comptabilité n'est encore intégré. Il ne faut donc pas déduire de la présence du moteur que les opérations sont déjà comptabilisées en production.

Les règles restent inchangées : frais client sans effet comptable ; commission seulement explicite ; remontée commission = transfert interne ; historique, échec, attente, ambiguïté et doublon ne postent pas ; aucun solde négatif automatique.

## Résolution du sens de l'opération

`KioskoOrangeMoneyClassificationResolver` combine désormais le libellé reconnu et l'identité du point de vente. Un dépôt requiert le point de vente comme émetteur ; un retrait requiert le point de vente comme bénéficiaire ; un transfert générique suit la partie correspondante. Une direction contradictoire, une identité absente ou une correspondance partielle est renvoyée en vérification.

Les statuts échoué, annulé et en attente sont préservés dans l'opération classifiée mais restent rejetés par le moteur comptable, qui n'accepte que `CONFIRMED` dans la période active. Sept tests de classification sont ajoutés, non exécutés.

## Consentement, dédoublonnage et rôle — précisions de sécurité

- Le paramétrage SMS et l'ouverture comptable sont limités aux rôles `owner`, `mother_account`, `org_admin` et `manager`.
- L'identité commerciale est verrouillée après ouverture ; une future modification devra passer par une procédure d'audit/ajustement.
- Le consentement SMS peut être révoqué, il est persisté dans Room et relu au moment de la capture/import. Si l'utilisateur le révoque pendant l'import, celui-ci s'arrête et n'est pas marqué complet.
- La réautorisation vérifie `READ_SMS` et `RECEIVE_SMS`; un rattrapage historique est lancé par les rôles de gestion pour récupérer les messages manqués.
- Chaque événement a un UUID local scoped organisation/point de vente/appareil. La clé transactionnelle serveur demeure `sms:orangemoney:<transaction_id>` ; le serveur reste responsable du conflit cross-device.


## Correctif de commission — 5 novembre 2026

- Le classificateur retire la commission des opérations `TRANSFER_SENT` et `TRANSFER_RECEIVED`.
- Le moteur comptable rejette en plus une commission positive explicitement fournie sur un transfert ; aucun mouvement n'est inscrit.
- Les dépôts et retraits clients conservent la règle de commission uniquement lorsque la commission est explicitement présente dans le SMS.
- Cette règle est volontairement prudente jusqu'à l'intégration d'un annuaire vérifiable des autres points de vente.

## Prompt 1.1 — correction de sécurité et extraction du solde après opération (5 novembre 2026)

- Le parseur ignore désormais immédiatement les SMS OrangeMoney qui contiennent des marqueurs OTP/PIN ou un code personnel de vérification. Ils sortent du flux avant création d'une ligne « à vérifier », avant ledger, outbox, affichage ou reçu. Les messages de transaction gardent le filtrage strict sur l'expéditeur exact OrangeMoney.
- Le modèle confirmé conserve le champ Nouveau Solde sous forme décimale canonique en texte (balance_after_xaf), afin de préserver les centimes sans arrondi binaire. Ce champ est informatif : il n'alimente ni le solde OM, ni le cash, ni les commissions.
- Room passe de la version 7 à 8 avec migration additive MIGRATION_7_8 ; le payload structuré synchronisé inclut le solde après opération. Version du parseur portée à 2.
- Les règles déjà validées restent inchangées : identité du point de vente par numéro ET nom, dépôt/émetteur, retrait/bénéficiaire, transferts selon le rôle, frais client hors comptabilité, commission séparée, transferts génériques sans commission automatique, ambiguïtés et contradictions sans post.
- Limites restantes : un seul gabarit de transaction OrangeMoney est couvert par fixture confirmée ; les autres variantes restent en revue. L'horodatage métier reste celui fourni par Android (réception/import), et non une date extraite du corps. Aucune clôture journalière, hiérarchie parent/enfant, ledger serveur ou signature cryptographique de reçu n'est ajoutée dans ce correctif.
- Vérification locale du parseur Kotlin avec kotlinc : fixture validée, solde exact 1105.75, OTP ignoré, PIN ignoré, solde mal formé mis en revue et expéditeur non exact ignoré. Ce contrôle ciblé ne remplace pas Gradle/JUnit. Les trois nouveaux tests JUnit sont ajoutés mais non exécutés ; aucun build Android, workflow CI, migration Room sur appareil, mutation Supabase ou déploiement n'a été exécuté.
- Statut de Prompt 1.1 : JAUNE / correction de code intégrée, couverture et validation appareil encore incomplètes.
