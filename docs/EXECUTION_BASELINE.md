# Kiosko — État d'exécution unique

Mise à jour : 2026-11-01  
Référentiel normatif : prompts 00–07 et cahiers des charges versionnés.  
Journal unique de travail sur `main`.

## Objectif
Construire et livrer les sept applications Android et leur socle/backend partagés, avec des preuves locales traçables.

## Règles actives
- Dépôt `KioskoERP/Kiosko`, branche `main` uniquement; aucune branche ni PR.
- Pas de CI, déploiement, publication, dépense ou mutation distante Supabase sans accord écrit explicite.
- Les exigences de sécurité du socle commun s'appliquent aux sept applications.
- Une anomalie constatée devient une action de correction dans le périmètre autorisé.

## État technique initial
- Modules Gradle : `:app` (Kiosko), `:core:shared` et six modules `:apps:*`.
- Configuration Gradle constatée : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26.
- Versions de référence définies au prompt 0.1 : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.
- Build et tests Android : non exécutés à la clôture du prompt 0.1.
- Aucune mutation Supabase effectuée dans le prompt 0.1.

## Journal d'exécution
| ID | Action | État | Livrable |
|---|---|---|---|
| RESET-001 | Fixer prompts et cahiers comme sources normatives | Terminé | Journal courant |
| RESET-002 | Inventorier les sources et produits | Terminé pour les prompts 00–07 et cahiers 01–07 | `docs/MATRICE_TRAÇABILITE_INITIALE.md` |
| 0.1 | Cadrage technique, comparaison des piles, architecture, conventions, IDs, bibliothèques/licences, versions et distribution | **Terminé** | `docs/DECISIONS_TECHNIQUES_0.1.md` |
| 0.1-HO | Fichier de passation du socle commun | **Terminé** | `docs/PASSATION_0.1.md` |
| 0.2 | Schéma PostgreSQL commun et migrations préparées non appliquées | À commencer après accord écrit | Prompt 0.2 |
| RESET-004 | Implémentations, builds et tests des lots suivants | À poursuivre suivant les prompts | — |

## Décisions communes maintenant fixées
- Android natif Kotlin / Jetpack Compose.
- Monorepo, noyau partagé et sept applications distinctes.
- Distribution privée par APK directs.
- Identifiants Android actuels retenus.
- Matrice cible JDK 17 / Gradle 9.6.0 / AGP 9.5.0 / Kotlin 2.4.21 / SDK 36 / minSdk 26.
- Les règles de confidentialité PIN/OTP définies par le prompt commun restent applicables.

## Prochaine action
Prompt 0.2 — concevoir le schéma PostgreSQL partagé, produire les migrations ordonnées non appliquées, la description de `sync_queue` et le dictionnaire de données, après accord écrit.
