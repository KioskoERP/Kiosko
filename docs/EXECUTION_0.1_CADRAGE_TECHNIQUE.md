# Exécution 0.1 — cadrage technique et architecture

Date : 2026-11-01  
Périmètre strict : prompt commun 0.1 uniquement. Aucun travail 0.2+ inclus.  
Référentiel de preuve : fichiers actuellement accessibles sur `main`. Le fichier source exact du prompt 00 n'a pas été retrouvé par son chemin supposé ni par recherche GitHub; les éléments ci-dessous sont donc un relevé d'état technique, pas une transcription exhaustive du prompt.

## Décisions/état vérifiés

| Sujet | État observé | Verdict 0.1 |
|---|---|---|
| Dépôt | Monorepo `KioskoERP/Kiosko`, branche de travail `main` | Vérifié |
| Architecture Android | Kotlin + Android Gradle Plugin; modules déclarés dans `settings.gradle.kts` | Vérifié statiquement |
| Modules | `:app`, `:core:shared`, `:apps:bootik`, `:apps:zipple`, `:apps:naxa-services`, `:apps:cotiz`, `:apps:loyable`, `:apps:naxa-hotel` | Vérifié |
| Versions racine | AGP `8.10.1`; Kotlin Android et Compose `2.1.20` | Vérifié statiquement |
| SDK | Fichiers Gradle précédemment inspectés : compile/target 35, min 26 | Vérifié statiquement; à confirmer par build |
| Dépendances communes | Modules applicatifs dépendent de `:core:shared` selon inspection antérieure | Vérifié statiquement |
| Convention d'identifiants | `ProductApp.kt` expose les codes produits | Partiellement vérifié; conventions complètes à rapprocher du prompt |
| Catalogue versions | `gradle/libs.versions.toml` absent à ce chemin | Écart constaté |
| Documentation de décisions | README décrit Kotlin natif, monorepo et sept applications | Vérifié |
| Build/compilation | Aucun build exécuté dans cette tâche | Non exécuté |
| Licences/dépendances autorisées | Inventaire complet non établi | Non vérifié |

## Actions réalisées
- Inspection des fichiers racine : `README.md`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`.
- Vérification des huit modules déclarés et des versions racine.
- Recherche du fichier source du prompt commun dans le dépôt : chemin supposé absent et recherche GitHub sans résultat.

## Écarts / blocages
1. Le prompt 00 original n'est pas récupérable via les chemins/recherches effectués. Il faut le retrouver dans les documents versionnés ou l'archive source avant de certifier chaque critère exact de 0.1.
2. `gradle/libs.versions.toml` est absent; versions centralisées non configurées à cet emplacement.
3. Aucun build local n'a été lancé; compatibilité réelle AGP/Kotlin/JDK/SDK non prouvée.
4. Inventaire des dépendances et licences non finalisé.

## Verdict
**0.1 partiellement exécuté, non certifié conforme.** La structure et les versions déclarées sont relevées; la preuve normative complète, l'inventaire licences/dépendances et le build restent ouverts.

## Hors périmètre
Aucune modification Supabase, schéma commun, RLS, authentification, synchronisation, notifications, abonnement, IA, distribution ou déploiement.
