# Audit de conformité — Prompts 0–1 / Kiosko

**Audit révisé le 2026-11-01.** Ce document décrit le code présent, non une conformité globale. Le cadrage et les décisions du prompt 0.1 sont dans [docs/DECISIONS_TECHNIQUES_0.1.md](DECISIONS_TECHNIQUES_0.1.md); le journal courant est [docs/EXECUTION_BASELINE.md](EXECUTION_BASELINE.md).

## État corrigé du dépôt

| Sujet | Preuve actuelle | Statut |
|---|---|---|
| Pile native | AGP Android + Kotlin + Compose dans les configurations Gradle | Présent statiquement |
| Structure monorepo | `settings.gradle.kts` : `:app`, `:core:shared`, `:apps:bootik`, `:apps:zipple`, `:apps:naxa-services`, `:apps:cotiz`, `:apps:loyable`, `:apps:naxa-hotel` | Huit projets : sept applications et un noyau partagé déclarés |
| Identifiants | `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel` | Sept IDs distincts présents |
| Socle partagé | `core/shared/src/main/java/com/naxa/core/ProductApp.kt` contient les sept codes métier | Partiellement présent; domaine partagé à construire |
| Versionnement | AGP 8.10.1, Kotlin 2.1.20; compile/target SDK 35; min SDK 26 | Configuration existante; matrice cible 0.1 non appliquée |
| FR/EN | Ressources de langue repérées dans le module Kiosko | Couverture complète des sept apps non établie |
| Hors connexion | Aucun moteur complet Room/outbox/synchronisation n'est démontré par le starter observé | À construire dans les prompts dédiés |
| SMS / OTP | Aucun récepteur/parser SMS fonctionnel observé dans le code Android consulté | À construire; accès SMS soumis à autorisation Android/Play |
| Build Android | Aucune sortie de build conservée dans cette passe | Non exécuté / non prouvé |

## Corrections d'assertions antérieures

- L'ancien rapport affirmait que `settings.gradle.kts` n'incluait que `:app`; c'était incorrect. Il déclare `:app`, `:core:shared` et six modules `:apps:*`.
- L'ancien rapport affirmait que l'identifiant Kiosko était `com.kiosko`; c'était incorrect. L'identifiant actuel est `com.naxa.kiosko`.
- La famille de sept modules APK est donc déjà déclarée dans Gradle. L'asymétrie restante est le nom `:app` pour Kiosko alors que les six autres sont sous `:apps:*`; la cible uniforme est définie dans le document 0.1.

## Portée exacte de 0.1

Le prompt 0.1 demandait un cadrage sans code. Le livrable documentaire a été exécuté dans `docs/DECISIONS_TECHNIQUES_0.1.md`. L'absence de moteur métier, de parseur SMS, de base Room complète ou de build réussi n'annule pas ce livrable; ces tâches seront exécutées sous les prompts correspondants après leurs autorisations.

## Suite autorisée après accord
1. Prompt 0.2 : schéma commun et migrations SQL préparées mais non appliquées.
2. Étapes de code : harmonisation des modules, centralisation versions, build local et tests.
3. Prompts dédiés : RLS/isolement multi-tenant, offline/sync, SMS/OTP, puis verticales applicatives.

Aucune CI, migration appliquée, mutation distante Supabase ni aucun déploiement dans cet audit.
