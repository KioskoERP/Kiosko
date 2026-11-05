# Fiche de passation — Kiosko / Prompt 1.1

## 1. Fait

- Correction du filtre de sécurité : un SMS contenant OTP, PIN ou code personnel de vérification n'est plus transformé en ligne à vérifier ; il est écarté avant persistance et synchronisation.
- Extraction du champ Nouveau Solde dans le modèle OrangeMoney confirmé, conservation décimale exacte (1105.75) sans l'utiliser dans les calculs du ledger.
- Migration Room locale 7→8, version de parseur 2, propagation du champ au reçu et au payload métier structuré.
- Règle OrangeMoney validée conservée : sender strict, identité POS numéro + nom, dépôt côté émetteur, retrait côté bénéficiaire, transfert suivant le rôle, frais client hors comptabilité, commissions séparées.

## 2. Fichiers créés ou modifiés

- Modifiés : core/shared/src/main/java/com/naxa/core/sms/KioskoOrangeMoneySmsParser.kt, core/shared/src/main/java/com/naxa/core/accounting/KioskoAccountingEntities.kt, core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt, core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt, core/shared/src/test/java/com/naxa/core/sms/KioskoOrangeMoneySmsParserTest.kt, core/shared/src/main/java/com/naxa/core/sms/KioskoSmsAccountingSetupSection.kt, docs/KIOSKO_ORANGE_MONEY_SMS_ACCOUNTING.md, README.md, STATUS.md, CONTINUITY.md.
- Créés : docs/MATRICE_PROMPT_1.1_ORANGE_MONEY.md, docs/PASSATION_KIOSKO_PROMPT_1.1.md.

## 3. Tables, fonctions et écrans concernés

- Room : kiosko_sms_transactions.balance_after_xaf, migration additive MIGRATION_7_8, base locale version 8.
- Parseur : KioskoOrangeMoneySmsParser.parse, filtres OTP/PIN et extraction Nouveau Solde.
- Repository : parseToEntity, parsedFrom, enqueueStructuredTransaction ; le champ informatif accompagne le message structuré.
- Écran/reçu : KioskoSmsAccountingSetupSection restitue le nouveau solde sur le reçu. Aucun nouvel écran de comptabilité n'est créé dans ce correctif.

## 4. Décisions techniques retenues et leur raison

- Un solde après opération est stocké comme texte décimal canonique : pas d'arrondi flottant ; il constitue une donnée source informative, pas une nouvelle écriture comptable.
- Les OTP/PIN/code personnels sont filtrés avant toute création de transaction ; aucune donnée secrète n'entre dans Room, le ledger, l'outbox ou le reçu.
- Les inconnues et formats non couverts restent en revue ; le parseur ne déduit pas un format depuis le seul préfixe CI/CO/PP/MP.
- La classification directionnelle validée n'est pas modifiée.

## 5. Points ouverts et questions

- Un seul gabarit complet de transaction a une fixture confirmée ; les autres variantes OrangeMoney, y compris messages clients et statuts spéciaux, restent à qualifier sans supposer qu'elles sont couvertes.
- Le timestamp métier utilise encore la date de réception/import Android ; les clôtures, ajustements post-clôture avec justificatifs, rapports mensuels, hiérarchie parent/enfant, ledger serveur et synchronisation descendante, signature cryptographique des reçus restent hors de cette tranche.
- JUnit/Gradle, build Android et migration Room sur appareil ne sont pas exécutés. Le contrôle ciblé kotlinc ne prouve pas la compilation complète de l'application.

## 6. Prochain prompt recommandé

Prompt 1.2 — contrôler la cohérence des soldes d'ouverture et des trois comptes OM/cash/commission, l'idempotence des événements et la file de revue à partir des règles déjà validées, sans requalifier arbitrairement les messages inconnus. Avant toute nouvelle extension de templates, exploiter les exemples SMS déjà disponibles dans les conversations et les cahiers ; ne pas demander à nouveau les mêmes décisions à l'utilisateur.

## 7. Actions qui demandent accord explicite

- Aucune action supplémentaire n'a été exécutée ou requise pour ce commit source.
- Ne pas lancer CI/GitHub Actions, build APK publié, déploiement, ni migration Supabase de production sans autorisation écrite spécifique. La migration Room 7→8 s'appliquera uniquement à la base locale lors de la prochaine ouverture de l'application.

Étape terminée. J'attends ton accord avant de passer à la suivante.