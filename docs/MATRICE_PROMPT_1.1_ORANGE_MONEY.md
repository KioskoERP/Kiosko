# Matrice de traçabilité — Prompt 1.1 / OrangeMoney

| Exigence ou décision validée | Implémentation | Preuve source | État |
|---|---|---|---|
| Expéditeur SMS exact OrangeMoney | KioskoOrangeMoneySmsParser.parse | KioskoOrangeMoneySmsParserTest | Présent |
| OTP/PIN/code personnel jamais persisté | Filtre précoce parseur → Ignored → aucune ligne transactionnelle | Tests source OTP/PIN ; harnais Kotlin local PASS | Corrigé / validation JUnit à exécuter |
| ID CI/CO/PP/MP et type Dépôt/Retrait/Transfert | Parseur et resolver existants | Tests parser + resolver | Présent pour gabarit confirmé ; variantes non prouvées |
| Identité POS = numéro + nom concordants | KioskoOutletSmsIdentityMatcher | Tests matcher existants | Présent |
| Dépôt = POS émetteur ; retrait = POS bénéficiaire | KioskoOrangeMoneyClassificationResolver | Tests resolver existants | Présent |
| Frais client affichés, hors ledger | client_fee_xaf, séparé du moteur | tests engine/resolver | Présent |
| Commission séparée ; transfert générique sans commission | resolver + engine | tests resolver/engine | Présent |
| Nouveau solde après opération extrait sans modifier ledger | balance_after_xaf, migration Room 7→8, receipt | fixture 1105.75 ; harnais Kotlin local PASS ; 3 nouveaux JUnit source | Implémenté / JUnit non exécuté |
| Historique importé hors comptabilité ; doublons frauduleux | repository local et garde-fou serveur existants | tests source existants | Présent dans le code, preuve appareil/serveur non relancée |
| Pas de CI / pas de déploiement / pas de mutation Supabase | aucune action de ce type | absence d'action pendant ce lot | Respecté |

## Résultat

Prompt 1.1 reste JAUNE : correctifs de sécurité et d'extraction intégrés au code source ; Gradle/JUnit, compilation Android, migration Room sur appareil et recette du flux réel non exécutés. Le parseur ne couvre automatiquement que le format confirmé fourni, les autres variantes restant en vérification.