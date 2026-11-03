# Audit du code — Prompts 0–1 / Kiosko

Mise à jour : 2026-11-01  
Le présent document décrit l'architecture et les fichiers observés. Le résultat documentaire de 0.1 est [docs/DECISIONS_TECHNIQUES_0.1.md](DECISIONS_TECHNIQUES_0.1.md).

## Architecture Gradle actuelle
| Module | Type | `applicationId` / namespace |
|---|---|---|
| `:app` | Application Kiosko | `com.naxa.kiosko` |
| `:core:shared` | Bibliothèque Android commune | namespace `com.naxa.core` |
| `:apps:bootik` | Application Bootik | `com.naxa.bootik` |
| `:apps:zipple` | Application Zipple | `com.naxa.zipple` |
| `:apps:naxa-services` | Application NAXA Services | `com.naxa.services` |
| `:apps:cotiz` | Application CotiZ | `com.naxa.cotiz` |
| `:apps:loyable` | Application Loyable | `com.naxa.loyable` |
| `:apps:naxa-hotel` | Application NAXA Hotel | `com.naxa.hotel` |

## Configuration actuelle et cible décidée
- Actuel : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26.
- Cible cadrée : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.
- Distribution : APK privés directs, signés par application.
- Convention cible : Kiosko rejoint les six autres sous `:apps:kiosko`.

## Couverture du prompt 0.1
Le document de décisions fournit la comparaison des piles, le choix monorepo, la structure et les saveurs, les conventions de nommage et d'internationalisation, les thèmes, la gestion d'erreurs et de journaux, les versions, les sept identifiants et les bibliothèques avec licences.

## Fichiers de référence
- `settings.gradle.kts`
- `build.gradle.kts`
- `gradle.properties`
- `app/build.gradle.kts`
- `core/shared/build.gradle.kts`
- `apps/*/build.gradle.kts`
- `core/shared/src/main/java/com/naxa/core/ProductApp.kt`

## Suite
Le prompt 0.2 décrit et prépare le schéma PostgreSQL commun, les migrations non appliquées, le dictionnaire et `sync_queue`.
