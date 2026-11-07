# Passation de continuité — Kiosko / Prompt 1.2

**Date :** 5 novembre 2026  
**Branche :** `main`  
**Révision de code contrôlée :** `bbb2da3b8a7567660ab654c32ce5c56689f9cfcd`

## 1. Position dans le canevas de prompts

- **Prompt 1.1 — OrangeMoney :** tranche source réalisée et fiche de passation existante. Elle a ajouté la protection OTP/PIN, le champ « Nouveau solde » informatif et les règles de direction liées à l'identité du point de vente. Le statut d'intégration reste JAUNE : tests JUnit/Gradle, build Android et recette appareil ne sont pas exécutés.
- **Prompt suivant autorisé : Prompt 1.2.** La passation 1.1 le définit comme le contrôle de cohérence des soldes d'ouverture OM/cash/commission, de l'idempotence et de la file de revue. L'utilisateur a confirmé la poursuite le 5 novembre.
- Les exigences récentes multi-services et IA locale-first s'ajoutent à ce travail; elles ne remplacent pas les règles comptables déjà validées.

## 2. Décisions métier à préserver

- Les frais client sont affichés mais n'entrent pas dans les soldes du point de vente. La commission est un compte séparé.
- OrangeMoney : expéditeur exact `OrangeMoney`; direction dépôt/retrait déterminée par le rôle du point de vente (numéro + nom), avec transfert sans commission selon la règle validée.
- MTN : `MobileMoney` est le seul autre identifiant exact confirmé. Le SMS AXX fourni est un SMS client de paiement marchand; le solde de portefeuille du client ne doit jamais être traité comme le solde MTN du point de vente.
- Les formats non reconnus, ambigus, échoués, annulés ou non confirmés restent visibles pour revue et hors comptabilité. L'ID de transaction dupliqué ne doit pas être comptabilisé.
- Les floats doivent être séparés par réseau; les avoirs/stocks ENEO, Camwater, Canal+, TV, crédit téléphonique, forfaits et autres services doivent être séparés par service.
- IA : chemin local-first. Les gabarits confirmés et empreintes de règles déjà apprises restent locaux; seuls les formats réellement inconnus sont des candidats à l'analyse. Le consentement SMS ne vaut pas consentement d'envoi du contenu à un fournisseur IA.

## 3. Changements source apportés dans cette reprise

- Moteur comptable : ajout de `MERCHANT_PAYMENT_RECEIVED` pour créditer un float réseau sans toucher à la caisse ni à la commission; contrôles renforcés sur les commissions inattendues ou incohérentes.
- Redactor : masquage renforcé des numéros, dates, noms composés ou en majuscules, références transactionnelles CI/CO/PP/MP, références alphanumériques et e-mails; les montants XAF/FCFA sont conservés.
- Tests sources : réception marchand MTN, rejets de commissions, protection des informations personnelles et routage local-first.
- Le client Edge et les adaptateurs Gemini/Groq/OpenRouter existent dans le dépôt, mais l'appel IA n'est toujours pas branché au récepteur/importeur Android; aucune clé API n'est configurée.

## 4. Vérification et état

- Harnais Kotlin ciblé (`kotlinc`) : **PASS** sur les invariants de ledger ajoutés, la minimisation des données et la décision local-first.
- JUnit/Gradle, build Android, test Deno, test PostgreSQL et recette sur téléphone : **NON EXÉCUTÉS**.
- Aucun appel à Gemini, Groq ou OpenRouter; aucun secret fournisseur ajouté.
- Aucun changement de migration Supabase, aucune exécution de migration distante, aucun déploiement, aucune APK publiée et aucun workflow CI déclenché.

## 5. Travail restant pour Prompt 1.2 et ses extensions

1. Vérifier les soldes d'ouverture, les trois comptes OM/cash/commission, les événements idempotents et la file de revue.
2. Raccorder ensuite le moteur multi-services à Room, avec des soldes d'ouverture distincts par réseau/service; ne pas utiliser un solde d'ouverture OM comme solde MTN ou ENEO.
3. Relier le cas MTN AXX au ledger uniquement après configuration/validation du float MTN d'ouverture. La nouvelle opération du moteur n'est pas encore appelée depuis le repository.
4. Construire les parseurs par service à partir de SMS réels déjà fournis et de nouvelles fixtures nécessaires; ne pas supposer qu'un nom d'expéditeur déduit est officiel.
5. Ajouter un consentement IA explicite et révocable, distinct du consentement SMS, puis relier l'appel API uniquement pour les candidats inconnus et redacted. Les gabarits connus doivent rester traités localement.
6. Garder les messages sans ID fournisseur dans la revue, sans inventer de numéro de transaction ni autoriser leur comptabilisation.
7. Exécuter JUnit/Gradle, compilation Android, tests Deno/PostgreSQL et recette appareil dans les environnements de test autorisés avant de revendiquer le vert.

## 6. Contraintes d'exécution

- Travailler sur `main` comme autorisé.
- Pas de Vercel, pas de publication APK, pas de release/production, pas de migration Supabase production et pas d'appel API payant sans autorisation spécifique.
- Ne pas inscrire de clé fournisseur dans le dépôt.
- Le statut demeure **JAUNE** jusqu'à l'intégration Room/runtime et aux preuves de tests complètes.

## Addendum — première exécution du Prompt 1.2 — 5 novembre 2026

- La requête Room `pendingActivationTransactions` n'exclut plus `transaction_id IS NULL`.
- `KioskoSmsActivationPolicy` tranche avant la complétude du message : les événements pré-coupure deviennent historiques, y compris sans ID; les événements sans ID à partir de la coupure restent en revue.
- Les événements sans ID ne reçoivent pas d'ID artificiel et restent hors synchronisation structurée.
- L'interface de consentement distingue maintenant les candidats multi-services du paramétrage d'identité OrangeMoney et exclut explicitement l'envoi à une IA.
- Le harnais Kotlin dédié à cette politique : **PASS**. Le test Room/Android complet reste à exécuter.
- Révision de code de cette première tranche : `b19b5e45aa1f9834e1e8e61796865e729a0ced86`.

## Addendum — deuxième tranche Prompt 1.2 — 7 novembre 2026

- Les événements sans ID fournisseur restent dans la file d'activation; la coupure temporelle est évaluée avant la complétude des champs. Les dates invalides sont en revue.
- La file des opérations non comptabilisées est visible dans l'interface et peut être actualisée même lorsqu'elle est vide.
- Le moteur OM refuse les commissions supérieures au montant; les trois soldes restent inchangés en cas de rejet.
- Les SMS comportant OTP/PIN/code secret sont marqués `[SECRET_DATA]` et passent en revue manuelle, hors route IA.
- Contrat de régression ajouté : `local-schema/tests/test_kiosko_prompt12_accounting_review.py`.
- Harnais Kotlin/JVM ciblé : **12 assertions PASS**; contrôle source GitHub : **11 invariants PASS**.
- Révision contrôlée : `6f5b3d5220a21614173f8b50bfa6710ef7840a1d`.

### Conditions de clôture qui restent non remplies
- JUnit/Gradle et build Android/Room non exécutés; le dépôt n'a pas de `gradlew` et Gradle n'est pas disponible dans l'environnement.
- Test Python de contrat, Deno, PostgreSQL temporaire et appareil Android non exécutés.
- Ledger multi-services encore non raccordé à Room; pas d'appel Gemini/Groq/OpenRouter ni consentement IA distinct.
- Aucun déploiement, migration Supabase distante, APK ou CI déclenché.

**Prompt 1.2 demeure en cours — JAUNE.**

## Addendum — garde-fou finalisation MTN AXX — 7 novembre 2026

- Défaut découvert à l'audit : `finalizePendingTransaction` appelait le modèle OrangeMoney pour un SMS MTN AXX dont l'opération vaut `MERCHANT_PAYMENT`, ce qui pouvait lever une exception.
- Le dispatch MTN est maintenant distinct et précède `parsedFrom()`; le paiement marchand confirmé et correctement identifié reste en revue avec `MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED`. Il ne touche pas au ledger tant que l'ouverture du float MTN n'existe pas.
- Les statuts non confirmés sont conservés; l'identité ambigüe/non reconnue reste en revue.
- Tests `KioskoMtnFinalizationPolicyTest` ajoutés et contrat Python mis à jour.
- Harnais Kotlin/JVM ciblé : **15 assertions PASS**; vérification source : **12/12 PASS**.
- Révision contrôlée : `e8bdca7759adbf08852536b71dcaa1886e6710f3`.

### Prochain travail technique
Raccorder le moteur multi-services au repository/Room avec comptes d'ouverture distincts (`FLOAT_MTN_MOBILE_MONEY`, Orange Money, comptes de services) et tests Room. Ne pas faire passer AXX dans le moteur OM. Le statut reste JAUNE.
