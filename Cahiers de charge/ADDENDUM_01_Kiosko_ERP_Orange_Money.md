# Kiosko — Additif n° 1 au cahier des charges
## ERP Orange Money : SMS, comptabilité, point de vente et profil

- **Version :** 1.0
- **Date :** 4 novembre 2026
- **Document de base :** `Cahiers de charge/Cahier_des_charges_01_Kiosko.pdf`
- **Portée :** complément fonctionnel et comptable propre à Kiosko. Le cahier de base reste en vigueur ; cet additif précise les règles Orange Money sans supprimer ni remplacer les exigences du socle commun.
- **Statut :** décisions métier validées par le propriétaire du projet ; implémentation à réaliser et à tester.

> Cet additif est conservé dans le même répertoire que le cahier de charges Kiosko afin de le versionner sans réécrire le PDF de référence. Toute évolution future devra mettre à jour cet additif et la matrice de traçabilité.

## 1. Objectif

Faire évoluer Kiosko vers un ERP de gestion d'un point de vente Orange Money : import et lecture automatiques des SMS utiles, classement fiable des opérations, comptabilisation séparée du float OM, du stock cash et des commissions, recherche des transactions, édition de reçus, gestion de plusieurs points de vente, fonctionnement hors connexion et audit complet.

L'implémentation doit réutiliser l'architecture Kiosko existante (application Android, noyau partagé, Room, file de synchronisation et backend Supabase). Il est interdit de créer une seconde comptabilité indépendante ou de rejouer les anciens SMS dans le ledger courant.

## 2. Invariants comptables obligatoires

### 2.1 Comptes distincts

Kiosko suit trois comptes indépendants, exprimés en XAF entiers :

1. **Solde OM** : float électronique disponible sur le compte Orange Money du point de vente.
2. **Stock cash** : espèces physiquement disponibles au point de vente.
3. **Compte commission** : commissions acquises et non encore remontées.

Les frais facturés au client peuvent être affichés comme information de transaction, mais ils n'ont **aucun effet** sur le solde OM, le stock cash ou le compte commission. Ils ne sont jamais ajoutés aux montants comptabilisés et ne sont jamais confondus avec la commission du point de vente.

### 2.2 Sens des mouvements

Le sens est défini du point de vue du point de vente Kiosko :

| Opération | Solde OM | Stock cash | Compte commission |
|---|---:|---:|---:|
| Dépôt client : le point de vente envoie du float OM au client | - montant | + montant | + commission acquise explicitement, si fournie |
| Retrait client : le point de vente reçoit le float OM du client et lui remet des espèces | + montant | - montant | + commission acquise explicitement, si fournie |
| Transfert reçu par le point de vente | + montant | inchangé | + commission seulement si elle est explicitement acquise |
| Transfert envoyé par le point de vente | - montant | inchangé | + commission seulement si elle est explicitement acquise |
| Remontée du solde commission vers OM | + montant | inchangé | - même montant |
| Frais client | aucun mouvement | aucun mouvement | aucun mouvement |

Règles complémentaires :

- Une remontée de commission est un transfert interne entre deux comptes suivis : elle crédite OM et débite le compte commission du même montant. Ce n'est pas une nouvelle commission gagnée.
- Une commission n'est acquise que si le SMS fiable et validé fournit explicitement son montant. Le système ne l'invente pas et ne la déduit pas des frais client.
- Un SMS sans commission explicite n'augmente pas le compte commission.
- Les soldes après opération sont calculés séparément pour OM, cash et commission.
- Les opérations échouées, annulées, en attente, ambiguës ou non confirmées ne génèrent aucune écriture.
- Une opération qui ferait passer un compte suivi sous zéro est mise en attente de vérification ; elle n'est pas postée automatiquement.
- Les corrections manuelles créent des écritures d'ajustement tracées. Une transaction source déjà validée n'est jamais réécrite silencieusement.

### 2.3 Libellés et données des parties

- Le type utilisateur est **Transfert** ; ne pas créer ou afficher un type distinct intitulé « Transfert inter-kiosk ».
- Les champs Émetteur et Récepteur conservent les numéros de téléphone présents dans le SMS pour les parties à la transaction. Ils ne sont pas remplacés par un identifiant technique de compte, d'organisation ou de point de vente.
- Les numéros de téléphone et le nom du compte du point de vente sont des attributs d'identification distincts. L'identité configurée du point de vente ne doit pas écraser les numéros des clients.

## 3. Identification et classification des SMS

### 3.1 Identité du point de vente

Lors de la configuration, l'utilisateur renseigne au minimum :

- le nom du point de vente ;
- le numéro de téléphone Orange Money associé ;
- le nom exact affiché par Orange Money pour ce compte.

Le moteur de classification utilise **conjointement le numéro configuré et le nom du compte** pour reconnaître le point de vente dans le SMS. Une seule correspondance ne suffit pas à autoriser une comptabilisation automatique.

### 3.2 Déduction du dépôt ou du retrait

Lorsque le SMS fournit les informations nécessaires :

- point de vente identifié comme émetteur (numéro et nom cohérents) : classer comme dépôt client du point de vue du point de vente ; OM diminue et cash augmente ;
- point de vente identifié comme récepteur (numéro et nom cohérents) : classer comme retrait client du point de vue du point de vente ; OM augmente et cash diminue.

Le moteur tient également compte du libellé et du type d'opération explicites du SMS. Il ne déduit pas une remise d'espèces à partir de la seule direction d'un transfert lorsque le message ne permet pas de le prouver.

### 3.3 Cas ambigus

- Si le numéro correspond mais que le nom ne correspond pas, ou inversement, classer **À vérifier**.
- Si les deux identifiants se contredisent, si le montant ou l'identifiant manque, si le type ne peut pas être déterminé ou si le SMS ne correspond à aucune règle connue, ne pas comptabiliser.
- Les alias de nom éventuellement autorisés sont configurés et validés par l'administrateur du point de vente ; ils sont versionnés et audités.
- Chaque règle de parsing est versionnée. Le résultat mémorise la version du parseur afin qu'une mise à jour future ne modifie pas rétroactivement l'interprétation d'une transaction déjà postée.

### 3.4 Identifiant et anti-doublon

- La clé de transaction normalisée est fondée sur l'opérateur et l'identifiant de transaction, dans le périmètre de l'organisation et du point de vente.
- Le premier SMS canonique validé est conservé comme source immuable.
- Un nouvel SMS distinct présentant le même identifiant de transaction pour le même opérateur et le même point de vente est signalé comme doublon/fraude à examiner et exclu des soldes.
- Une répétition technique d'une requête de synchronisation réutilise le même UUID d'opération ; un nouveau SMS possède un UUID d'opération distinct.
- Un doublon ne crée jamais un second mouvement OM, cash ou commission.
- Un même identifiant reçu dans un autre point de vente indépendant ne doit pas déclencher un faux positif entre les deux points de vente.

Le garde-fou serveur ajouté le 4 novembre 2026 est la première tranche de cette exigence ; son test d'intégration reste à exécuter.

## 4. Assistant de première installation et période historique

### 4.1 Parcours de démarrage

Le premier lancement présente un assistant dans cet ordre :

1. Création du profil personnel : nom, téléphone et photo facultative.
2. Création ou sélection du point de vente : nom commercial, numéro OM et nom du compte OM.
3. Présentation claire de la finalité des accès SMS et consentement explicite de l'utilisateur.
4. Demande des permissions Android nécessaires, uniquement après ce consentement.
5. Proposition d'importer les SMS historiques de transaction disponibles sur l'appareil.
6. Analyse, normalisation, déduplication et classement de l'historique.
7. Saisie des soldes d'ouverture : OM, cash et commission.
8. Rapprochement des trois soldes avec les montants réellement constatés par l'utilisateur.
9. Confirmation de la date et de l'heure de démarrage comptable.
10. Activation de la comptabilité en temps réel.

L'utilisateur peut reprendre un assistant interrompu sans perdre l'état de l'import ni réimporter les mouvements déjà traités.

### 4.2 Historique sans impact comptable

Tous les SMS historiques éligibles sont importés et analysés. Les données métier structurées sont conservées localement et présentées dans l'historique, mais chaque opération antérieure au démarrage comptable est marquée **Historique — hors période comptable**.

Un SMS historique :

- peut être recherché et consulté ;
- peut être utilisé pour le rapprochement et l'audit ;
- ne crée aucune écriture dans les comptes OM, cash ou commission ;
- ne modifie jamais les soldes d'ouverture ;
- ne doit jamais être rejoué dans le ledger courant, même après une réinstallation ou une synchronisation.

Le corps brut complet du SMS n'est pas synchronisé vers Supabase. Le traitement extrait les champs métier utiles ; les PIN, OTP, mots de passe et codes de sécurité sont exclus. Le stockage local respecte le stockage privé Android et les exigences de chiffrement définies dans l'architecture de sécurité.

### 4.3 Soldes d'ouverture et coupure comptable

Les soldes d'ouverture OM, cash et commission sont saisis ou confirmés par l'utilisateur. Ils ne sont **pas calculés à partir de l'historique SMS**.

La date/heure de coupure `accounting_started_at` est enregistrée en UTC et affichée dans le fuseau du point de vente (Africa/Douala par défaut pour le Cameroun). Elle est confirmée avec les trois soldes d'ouverture et le résultat du rapprochement.

- Avant la coupure : historique non comptabilisé.
- Après la coupure : une nouvelle transaction confirmée et classée sans ambiguïté devient éligible à la comptabilisation.
- Une opération reçue pendant l'assistant ou pendant que l'import est en cours est mise en file et n'est pas perdue.
- À l'activation, les opérations en file sont traitées dans l'ordre chronologique. La date de transaction du SMS, et non la seule date d'import, détermine la période.
- Une date source manquante ou incohérente entraîne une vérification manuelle, jamais un post automatique.
- La coupure ne peut pas être déplacée après activation sans opération d'ajustement/réouverture explicitement autorisée et journalisée.

La première nouvelle transaction après la coupure déclenche l'actualisation du tableau de bord et le suivi comptable normal. L'application ne doit toutefois pas attendre cette transaction pour enregistrer les soldes d'ouverture : les soldes existent dès la validation de l'ouverture.

## 5. Recherche et reçu

Depuis le tableau de bord, un accès **Rechercher une transaction** permet de :

- rechercher par numéro de téléphone du client ;
- rechercher par identifiant de transaction ;
- filtrer par période, type et statut ;
- afficher les transactions qui correspondent ;
- ouvrir le détail d'une transaction ;
- imprimer le reçu via le service d'impression Android ou partager un reçu PDF avec une action explicitement déclenchée par l'utilisateur.

Le reçu contient au minimum :

- nom et numéro du point de vente ;
- date et heure ;
- numéros émetteur et récepteur tels que relevés dans la transaction ;
- type de transaction ;
- montant en XAF ;
- identifiant de transaction ;
- statut ;
- commission, si elle est connue et applicable.

Les frais client peuvent être indiqués dans une ligne séparée à titre informatif seulement. Ils ne sont jamais présentés comme une commission du point de vente et ne modifient aucun solde.

Les reçus issus de la période historique affichent clairement la mention **Historique — hors période comptable**. La génération, l'impression ou le partage d'un reçu ne crée ni ne modifie aucune écriture comptable.

## 6. Profil et points de vente multiples

L'onglet **Profil** distingue deux objets :

### Profil personnel

- photo facultative ;
- nom d'affichage ;
- téléphone et coordonnées du compte ;
- sécurité du compte et sessions ;
- préférences de langue, thème et notifications ;
- aide, assistance et diagnostic.

### Identité du point de vente

- nom commercial ;
- numéro Orange Money ;
- nom de compte Orange Money et alias validés ;
- adresse et identifiant interne ;
- soldes d'ouverture, clôture, rapprochement ;
- autorisations SMS, historique d'import et état de synchronisation ;
- paramètres propres à ce point de vente.

Un utilisateur peut gérer plusieurs points de vente selon ses rôles et autorisations. Le sélecteur de point de vente doit toujours afficher le contexte actif. Les transactions, soldes, historiques, alertes et reçus sont isolés par organisation et point de vente conformément au modèle RLS existant.

Le libellé visible **Kiosque** est remplacé par **Point de vente** dans les écrans, paramètres, rapports, exports, notifications et traductions. En anglais, le libellé utilisateur correspondant est **Outlet**. Les identifiants techniques, tables, colonnes, clés de migration et noms d'API existants ne sont pas renommés si cela risque de casser la compatibilité.

## 7. Accès SMS : consentement, Android et distribution

### 7.1 Permissions strictement nécessaires

Pour les fonctions prévues, évaluer et demander seulement :

- `android.permission.READ_SMS` pour l'import historique ;
- `android.permission.RECEIVE_SMS` pour la réception des nouveaux SMS.

Ne pas demander `SEND_SMS` ou `WRITE_SMS` : Kiosko n'a pas besoin d'envoyer ni de gérer les SMS de l'utilisateur pour cette fonction.

Le parcours présente une explication dédiée avant l'invite système Android. L'utilisateur peut refuser, révoquer ou réactiver l'accès. En cas de refus, l'application reste utilisable avec un mode manuel clairement signalé ; elle n'essaie jamais de contourner la décision.

Après révocation, l'écoute s'arrête et Kiosko affiche l'état de permission. Les transactions déjà enregistrées ne sont pas supprimées.

### 7.2 Restriction de plateforme

Android documente `READ_SMS` et `RECEIVE_SMS` comme permissions dangereuses et fortement restreintes : l'installateur enregistré doit les autoriser explicitement dans la liste des permissions restreintes. Une invite de consentement dans l'application ne suffit donc pas à garantir que toutes les installations pourront les obtenir.

Le dépôt indique une distribution privée directe par APK. Ce canal devra être testé sur les appareils et installateurs réellement ciblés. Si Kiosko est distribué par Google Play, le cas d'usage doit être déclaré et accepté par Google Play. La politique actuelle liste notamment les transactions financières par SMS et la gestion financière par SMS parmi les exceptions susceptibles d'être examinées, mais leur approbation n'est pas automatique. Aucune promesse d'acceptation Play ne doit être faite avant décision officielle.

Références officielles consultées le 4 novembre 2026 :
- Android `Manifest.permission` : https://developer.android.com/reference/android/Manifest.permission
- Politique Google Play SMS/Call Log : https://support.google.com/googleplay/android-developer/answer/10208820

### 7.3 Confidentialité

- Ne jamais extraire, exploiter ou conserver PIN, OTP, mot de passe ou code de sécurité.
- Ne pas transmettre le corps brut complet des SMS au backend, à l'assistant IA, aux outils d'analyse ou à un service tiers.
- Analyser le SMS localement, puis ne synchroniser que les champs métier nécessaires, expurgés et rattachés au bon tenant/point de vente.
- Ne pas utiliser de SDK publicitaire, analytique ou de profilage ayant accès aux SMS.
- Exposer à l'utilisateur le nombre de messages analysés, ignorés, historiques, ambigus et rejetés comme doublons.
- Tracer la permission accordée/révoquée et l'import sans conserver le texte brut du SMS.

## 8. Architecture d'intégration obligatoire

Les composants sont des responsabilités logiques ; ils doivent réutiliser les modules et services présents plutôt que créer des systèmes concurrents.

| Composant logique | Responsabilité |
|---|---|
| SMS Listener | Réception des nouveaux SMS après autorisation |
| SMS Importer | Lecture et parcours de l'historique existant |
| Parser Orange Money | Extraction structurée et règles versionnées |
| Identity/Classifer | Correspondance conjointe numéro + nom du point de vente |
| Fraud Detection | Identifiants dupliqués, conflit et mise en quarantaine |
| Transaction Repository | Source locale unique des transactions Kiosko |
| Accounting Engine | Écritures OM, cash et commission avec idempotence |
| Sync Engine | Outbox hors ligne et synchronisation avec Supabase |
| Receipt Generator | Reçu imprimable/partageable |
| Dashboard/Search | Soldes, listes, filtres, recherche et alertes |
| Profile/Settings | Profil personnel, points de vente et paramètres |

Contraintes d'intégration :

- La transaction SMS source est immuable et possède un identifiant canonique.
- Les écritures du ledger sont rattachées à la transaction source et ne peuvent être créées qu'une fois.
- Le calcul des soldes utilise un seul moteur comptable partagé local/serveur ; les interfaces ne recalculent pas les soldes.
- Room conserve les données nécessaires hors connexion ; la file existante assure les reprises avec un UUID d'idempotence stable.
- La synchronisation respecte les scopes organisation/point de vente et les règles RLS ; aucun écran ne peut lire un autre point de vente hors autorisation.
- Les modifications de classification, ajustements, clôtures et résolutions de fraude sont historisés dans le journal d'audit append-only.
- Une panne réseau, un refus SMS ou une erreur de parsing ne doit jamais effacer une transaction déjà enregistrée ni modifier silencieusement un solde.

## 9. Clôture, rapprochement, journal d'audit et mode dégradé

- Le rapprochement initial des trois soldes est requis avant activation.
- Les écarts de rapprochement sont expliqués et résolus ou explicitement acceptés par une personne autorisée.
- Le journal d'audit conserve l'acteur, le point de vente, l'heure, l'action, la référence de transaction, les valeurs avant/après pertinentes et le motif ; il est append-only.
- Toute correction est une écriture d'ajustement liée à la transaction source ou à l'ouverture/clôture, jamais une modification destructrice.
- Si les SMS sont inaccessibles, si la permission est révoquée, si le parseur échoue ou si la synchronisation est indisponible, Kiosko indique clairement l'état, conserve les données locales et reprend sans doublon.
- L'interface distingue au minimum : confirmé/comptabilisé, historique hors période, à vérifier, en attente, échoué/annulé et doublon/fraude.

## 10. Critères d'acceptation et non-régression

La fonctionnalité n'est déclarée terminée que lorsque les tests automatisés, le build Android et les essais sur appareils réels sont réussis.

### Comptabilité

- Chaque opération du tableau de la section 2 produit exactement les mouvements attendus.
- Les frais client ne changent jamais les trois soldes.
- Une remontée de commission débite commission et crédite OM du même montant, sans créer de commission.
- Une commission explicite augmente uniquement le compte commission.
- Une transaction en échec, en attente, ambiguë ou en doublon ne change aucun solde.
- Aucun compte ne passe sous zéro par comptabilisation automatique.
- Les soldes après opération sont exacts et rapprochables.

### SMS, historique et identité

- Les tests couvrent les formats Orange Money réellement fournis, les variantes, les champs manquants et les messages non transactionnels.
- La classification automatique exige la cohérence du numéro et du nom du point de vente.
- Toute discordance est mise en vérification et exclue du ledger.
- L'import historique n'altère jamais les soldes d'ouverture ni le ledger courant.
- La coupure comptable est testée avant, à et après l'heure de démarrage.
- Le même identifiant transactionnel ne peut être comptabilisé deux fois ; une répétition technique reste idempotente.
- Les nouveaux SMS reçus pendant l'import ou hors connexion sont conservés puis traités sans perte ni doublon.

### Profil, recherche et reçus

- Un utilisateur autorisé peut rechercher par numéro, ID, période et type.
- Un reçu restitue les champs de la transaction et son statut ; les reçus historiques sont clairement marqués.
- Imprimer ou partager un reçu n'altère pas la comptabilité.
- Les données de plusieurs points de vente sont strictement isolées.
- Le terme Point de vente est utilisé dans toute l'interface sans migration destructive des identifiants techniques.

### Android, confidentialité et intégration

- Les scénarios permission accordée, refusée, refus permanent et révocation sont testés.
- Les permissions restent limitées à READ_SMS et RECEIVE_SMS pour ce périmètre.
- Les appareils ciblés et le processus réel de distribution APK permettent effectivement l'autorisation requise ; tout échec est documenté.
- Aucun PIN, OTP ou corps brut de SMS n'est envoyé au serveur.
- Le parcours fonctionne hors connexion, redémarrage inclus, et la synchronisation est idempotente.
- Les migrations, contrats PostgreSQL/pgTAP, Deno et sept builds Android passent sur la révision exacte à livrer.

## 11. Ordre de réalisation

1. Stabiliser les tests et la migration du garde-fou anti-doublon déjà ajoutés.
2. Ajouter le modèle local de transactions historiques et l'état de démarrage comptable sans toucher au socle existant.
3. Implémenter le parseur versionné et la classification par numéro + nom avec jeux d'essais basés sur les SMS réels.
4. Ajouter l'import historique, le listener Android et les scénarios de permission sur appareils.
5. Implémenter les écritures comptables OM/cash/commission et les tests de calcul.
6. Raccorder l'outbox existante et les tables/contrats Supabase avec RLS.
7. Ajouter recherche, détails, reçus et impression/partage.
8. Ajouter Profil, gestion de plusieurs points de vente et remplacement cohérent du libellé visible.
9. Réaliser la recette de clôture, rapprochement, mode dégradé et non-régression globale.

**Règle de livraison :** aucune phase ne passe au statut terminé sur la seule base d'un fichier créé ou d'un build simulé. Chaque livrable doit être relié à ses tests et à une preuve CI ou recette matérielle adaptée.


## 12. Gestion multi-appareils, transfert de terminal et synchronisation SMS différentielle

### 12.1 Connexion et rattachement

- Un utilisateur peut se connecter sur un second téléphone avec les identifiants de son compte existant, puis sélectionner un point de vente auquel il possède un rôle autorisé.
- L'accès est fondé sur l'authentification serveur, l'identifiant stable du point de vente et les autorisations du compte. Le nom commercial, le numéro OM et le nom de compte OM servent de contrôles complémentaires, jamais de preuve d'autorisation à eux seuls.
- Chaque terminal possède un identifiant d'appareil et un état : **principal**, **secondaire autorisé** ou **révoqué**. Le changement de terminal principal est explicite et audité. La révocation d'un terminal perdu doit être possible depuis un appareil autorisé ou le compte central.
- Les politiques d'accès SMS sont explicites par terminal et point de vente. Un terminal secondaire ne peut pas importer ou synchroniser les SMS sans permission Android accordée et autorisation applicative correspondante.

### 12.2 Synchronisation différentielle

- La référence de reprise est le dernier **checkpoint de synchronisation confirmé par le serveur**, rattaché au compte, au point de vente et au terminal. La seule date d'installation ou date locale ne suffit pas.
- Le nouveau terminal analyse les SMS localement, puis compare les identifiants canoniques et métadonnées avec les transactions déjà connues du serveur.
- Avant confirmation, afficher le nombre de transactions nouvelles, déjà connues, historiques hors période comptable, ambiguës et rejetées/doublons.
- L'utilisateur confirme l'import proposé. Les opérations sont transmises par lots idempotents ; le serveur renvoie un checkpoint seulement après acceptation durable du lot.
- Les SMS antérieurs à accounting_started_at restent historiques et ne sont jamais comptabilisés, même s'ils sont découverts sur un nouveau terminal.
- Les SMS déjà connus ne sont pas réécrits. Les identifiants dupliqués, contradictions d'identité ou statuts ambigus sont mis en quarantaine et exclus des soldes.
- Un échec réseau conserve localement le lot et son UUID d'opération stable pour reprise. Aucun retry ne crée une seconde écriture.

### 12.3 Parcours de transfert

1. L'utilisateur s'authentifie sur le nouveau téléphone.
2. Il sélectionne le point de vente.
3. Le serveur vérifie le compte, le point de vente, le rôle et l'état des appareils.
4. L'application explique le transfert et demande les permissions SMS nécessaires, avec consentement explicite.
5. Elle détecte les SMS potentiellement manquants depuis le checkpoint serveur et effectue la comparaison sans envoyer les corps bruts.
6. Elle présente le récapitulatif nouveaux/déjà connus/historiques/ambigus/doublons.
7. L'utilisateur confirme ; la synchronisation idempotente s'exécute et le serveur accuse réception.
8. L'utilisateur choisit explicitement si le nouveau terminal devient principal ; le changement est journalisé et les droits de l'ancien terminal sont actualisés.

### 12.4 Journal d'audit et sécurité

Le journal append-only enregistre au minimum : acteur, compte, point de vente, identifiant du terminal, date/heure serveur, événement, résultat, nombre d'éléments nouveaux/synchronisés/rejetés, et ancien/nouveau terminal principal lors d'un transfert. Il ne conserve pas inutilement les corps SMS bruts, PIN ou OTP.

Une révocation reçue en ligne bloque immédiatement les actions serveur du terminal concerné. Hors ligne, l'application ne peut pas connaître une révocation distante récente : elle limite donc l'accès aux données locales déjà autorisées et bloque les actions nécessitant une validation serveur actuelle jusqu'à la reconnexion. Les données locales restent chiffrées et protégées par le verrouillage de session.

### 12.5 Critères d'acceptation multi-appareils

- Connexion sur un second téléphone et sélection d'un point de vente autorisé ; refus d'un point de vente non autorisé.
- Identité de point de vente incohérente : import suspendu et aucune écriture comptable automatique.
- Synchronisation depuis un checkpoint confirmé : seules les transactions absentes sont proposées comme nouvelles.
- Retry du même lot : aucune transaction ni écriture supplémentaire.
- Historique pré-coupure : importable et consultable, jamais posté au ledger.
- Terminal révoqué : actions serveur refusées dès que la révocation est connue ; accès hors ligne limité et protégé.
- Transfert de terminal, changement de principal, consentement SMS et résultats d'import visibles dans l'audit.
- Tests de concurrence, perte réseau, reprise, doublons, checkpoint non confirmé et isolation tenant/point de vente.

## 13. Verrouillage de session configurable et authentification hors connexion

### 13.1 Politique de session

- Aucune option utilisateur **« Rester connecté »** n'est proposée.
- Le délai d'inactivité par défaut est **30 minutes** et se configure dans **Profil → Sécurité → Verrouillage automatique**.
- Valeurs autorisées : **1, 5, 10, 15, 30 ou 60 minutes**, ou **verrouillage à chaque sortie de l'application**. Le délai maximal configurable est 60 minutes.
- Toute activité utilisateur réelle réinitialise le compteur ; les tâches automatiques en arrière-plan ne comptent pas comme activité.
- Lorsque le délai le permet, afficher un avertissement deux minutes avant verrouillage, avec action **Continuer** qui réinitialise le délai.
- À expiration, verrouiller l'interface et demander une authentification. Préserver l'écran, les brouillons et les opérations non envoyées ; ne pas supprimer ni abandonner silencieusement le travail.
- Déverrouillage par biométrie Android si disponible et activée ; sinon par le secret de compte ou le mécanisme local sécurisé prévu. Les opérations sensibles peuvent exiger une réauthentification renforcée.

### 13.2 Mode hors connexion

- Le compteur, le verrouillage et la vérification locale fonctionnent sans Internet.
- Après une authentification en ligne réussie, l'application peut activer un moyen local de déverrouillage protégé par Android Keystore : biométrie et/ou PIN local selon la politique retenue. Aucun mot de passe en clair ni jeton serveur durable non protégé n'est stocké.
- Les données et brouillons hors connexion sont chiffrés. Les tentatives de PIN sont limitées avec délai progressif ; les règles de récupération ne doivent pas permettre de contourner le verrouillage.
- Hors connexion, seules les fonctions et données locales déjà autorisées sont accessibles. Les actions nécessitant une vérification serveur actuelle (gestion des appareils, révocation, changements d'accès ou opérations protégées) sont suspendues jusqu'au retour du réseau.
- À la reconnexion, vérifier l'état du compte, du terminal et des autorisations avant toute synchronisation. Les opérations en attente reprennent avec leurs identifiants idempotents.
- Une authentification locale hors ligne ne prouve pas qu'un compte ou terminal n'a pas été révoqué à distance depuis la dernière connexion ; cette limite doit être expliquée et compensée par le blocage des actions serveur jusqu'à validation.

### 13.3 Critères d'acceptation sécurité/session

- Le délai est initialisé à 30 minutes et les choix configurables sont persistés et appliqués.
- L'inactivité verrouille à l'heure prévue ; l'activité réelle et le bouton **Continuer** réinitialisent le délai.
- Aucun choix « Rester connecté » n'existe dans l'interface ou les préférences.
- Verrouillage et déverrouillage local fonctionnent sans réseau ; données locales chiffrées et brouillons préservés.
- Retour d'arrière-plan, redémarrage, changement d'heure système, expiration de jeton et révocation distante sont testés.
- Les actions serveur protégées restent bloquées hors ligne et après expiration jusqu'à authentification/validation appropriée.
- Aucune transaction en cours n'est perdue ou envoyée deux fois après verrouillage, reprise ou reconnexion.

Ces exigences s'intègrent au profil, au moteur de synchronisation et à la sécurité existants ; elles ne créent pas une seconde session, un second ledger ou un mécanisme de synchronisation parallèle.
