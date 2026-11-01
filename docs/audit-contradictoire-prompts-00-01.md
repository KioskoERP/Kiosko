# Audit contradictoire — Prompts 0–1

**Note historique révisée le 2026-11-01.** Le cadrage courant de 0.1 est désormais [docs/DECISIONS_TECHNIQUES_0.1.md](DECISIONS_TECHNIQUES_0.1.md), et le journal unique est [docs/EXECUTION_BASELINE.md](EXECUTION_BASELINE.md). Les conclusions ci-dessous ont été corrigées lorsqu'elles contredisaient l'état actuel de `main`.

## Méthode
Distinguer décision documentaire, présence du code et preuve de test. Une décision écrite ne prouve pas à elle seule une implémentation; une absence de build ne doit toutefois pas empêcher de livrer les décisions du prompt 0.1.

## Constats corrigés et dispositions

| Sujet | État corrigé au 2026-11-01 | Disposition |
|---|---|---|
| Prompt 0.1 | Le document de décisions a été livré dans `docs/DECISIONS_TECHNIQUES_0.1.md`; il contient les comparatifs, recommandations, conventions, IDs, licences et questions. | **Terminé sur le plan documentaire**; aucune implémentation dans 0.1 conformément au prompt. |
| Architecture Android | `settings.gradle.kts` inclut `:app`, `:core:shared` et six modules `:apps:*`; `:app` est l'application Kiosko. | La famille de sept APK et le socle partagé sont déclarés. La convention cible uniforme `:apps:kiosko` est documentée, pas encore appliquée. |
| Identifiants Android | Les modules Gradle actuels utilisent `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`. | Identifiants repris dans le cadrage 0.1; confirmation avant publication encore demandée. |
| Pile et versions | Fichiers racine : AGP 8.10.1, Kotlin 2.1.20; modules consultés : compile/target 35, min 26. | Matrice cible documentée en 0.1; migration de configuration à effectuer après accord écrit. |
| Android build | Configuration Gradle présente; aucun build local exécuté dans cette étape. | Non testé. Le prompt 0.1 demande un livrable de décisions sans code, pas un build. |
| Sources normatives | PDF du prompt 00 et des prompts 01–07 versionnés dans `Prompt/`; copie texte du prompt commun lue depuis l'archive fournie. | Ne plus présenter le prompt 00 comme introuvable. Les prompts verticaux doivent être traités à leurs étapes respectives. |
| SMS / OTP | Aucun parser SMS fonctionnel ni permission de réception n'a été implémenté dans le code Android consulté. | À construire dans les étapes qui le demandent; Play requiert déclaration et approbation pour les permissions SMS sensibles. |
| Backend / RLS | Les états de migrations et RLS précédemment relevés ne sont pas des preuves de conformité de l'isolation en production. | Tests d'isolation multi-tenant séparés; aucune mutation Supabase dans 0.1. |

## Actions réalisées dans le cadrage 0.1
- Comparaison Android natif / Flutter / Capacitor; choix motivé de Kotlin natif.
- Comparaison monorepo / dépôts séparés; choix du monorepo.
- Conventions de nommage, localisation, thèmes, erreurs, journaux et versionnement.
- Identifiants Android des sept applications et sélection des bibliothèques/licences.
- Intégration de l'exigence Google Play API 36 à compter du 31 août 2026 et de la politique d'accès aux SMS.

## Corrections restant liées à l'implémentation
- Après accord : harmoniser le nom de module Kiosko avec la convention `:apps:kiosko`, centraliser les versions Gradle, appliquer la matrice cible et lancer les builds locaux.
- Après accord sur le prompt 0.2 : préparer les migrations SQL et le dictionnaire sans appliquer les migrations.
- Les tests d'isolation RLS, les tests SMS et les recettes verticales relèvent de leurs prompts dédiés et doivent être exécutés avec preuves.

## Limites d'autorisation
Branche `main` uniquement. Pas de branche/PR, CI, déploiement, dépense ni mutation Supabase sans autorisation écrite. Le prompt 0.1 interdit explicitement le code et demande l'accord du porteur avant l'étape 0.2.
