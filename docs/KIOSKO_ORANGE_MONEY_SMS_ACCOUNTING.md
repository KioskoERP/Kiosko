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
| Transfert reçu | Montant | 0 | Inchangé | Aucun mouvement, sauf commission explicitement acquise |
| Transfert envoyé | 0 | Montant | Inchangé | Aucun mouvement, sauf commission explicitement acquise |
| Remontée commission | Montant | 0 | Inchangé | Diminue du même montant |
| Frais client | 0 | 0 | Aucun mouvement | Aucun mouvement |

Une remontée commission est un transfert interne : débit du compte commission et crédit du solde OM du même montant. Elle ne constitue pas une commission nouvellement acquise.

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

## Limite d'implémentation actuelle

Le garde-fou anti-doublon est ajouté au chemin de synchronisation serveur. Le dépôt ne contient pas encore le moteur complet de lecture SMS, de calcul des mouvements OM/cash/commission, ni l'écran Kiosko qui présente le listing et la file d'alertes. Ces composants restent à construire et à tester avant de déclarer la comptabilité Kiosko opérationnelle.

## Extension du périmètre par l'additif n° 1

Le cahier des charges métier complet est versionné dans `Cahiers de charge/ADDENDUM_01_Kiosko_ERP_Orange_Money.md`. Il précise notamment l'identification du point de vente par concordance simultanée du numéro Orange Money et du nom de compte, la mise en vérification des cas ambigus, l'import historique sans impact sur les soldes, le rapprochement et la coupure comptable, la recherche/reçu, le profil multi-points de vente et le parcours d'autorisation SMS.

Règle de classification renforcée : le numéro configuré seul ou le nom configuré seul ne suffit pas à autoriser un post automatique. Les deux doivent être cohérents. Une discordance produit un statut à vérifier et aucune écriture.

Le corps brut des SMS reste local au traitement et n'est pas synchronisé ; les champs comptables structurés nécessaires sont seuls conservés/synchronisés. Les opérations historiques restent hors ledger ; les trois soldes d'ouverture sont renseignés et rapprochés séparément.
