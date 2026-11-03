# Audit contradictoire — Prompts 0–1

Mise à jour : 2026-11-01  
Référence courante : [journal d'exécution](EXECUTION_BASELINE.md).

## Conclusion mise à jour
Le cadrage technique du prompt 0.1 est **TERMINÉ** et documenté dans [DECISIONS_TECHNIQUES_0.1.md](DECISIONS_TECHNIQUES_0.1.md). La passation est livrée dans [PASSATION_0.1.md](PASSATION_0.1.md).

## Faits de dépôt retenus
| Sujet | État constaté |
|---|---|
| Dépôt | `KioskoERP/Kiosko`, branche `main` |
| Modules Gradle | `:app`, `:core:shared`, six modules `:apps:*`; sept applications Android et un module partagé déclarés |
| IDs | Sept `applicationId` uniques, repris dans le document de décisions |
| Pile | Kotlin, plugins Android et Compose présents dans les fichiers Gradle |
| Configuration actuelle | AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26 |
| Cible de cadrage 0.1 | JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26 |
| Structure cible | `:apps:kiosko` et six autres applications sous `:apps:*`, avec `:core:shared` |
| Distribution | APK privés directs |
| Socle partagé | Identifiants des sept produits dans `ProductApp.kt` |

## Réalignements documentés
- Le dépôt contient déjà les sept applications et le module partagé; les anciens rapports indiquant que seul `:app` existait étaient incorrects.
- Les identifiants repris dans le cadrage correspondent aux valeurs `applicationId` des modules présents.
- La convention cible uniformise le module Kiosko sous `:apps:kiosko`.
- La matrice de versions de référence est déterminée dans le document 0.1.
- Les choix d'architecture et bibliothèques/licences sont fixés dans le document 0.1.

## Règles fonctionnelles SMS et confidentialité
Le produit est distribué directement par APK privé. La réception Android est prévue par `SMS_RECEIVED_ACTION` avec `RECEIVE_SMS`. La règle projet de confidentialité reste appliquée : aucun PIN/OTP n'est lu, conservé, transmis ou affiché; le SMS qui en contient est ignoré. Aucun SMS brut ni numéro personnel n'est envoyé à un service externe.

## Étape suivante
Le prompt 0.2 construit le schéma de données commun et livre les migrations non appliquées, le dictionnaire et la description de `sync_queue`.
