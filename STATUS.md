# Kiosko — Statut courant

Mise à jour : 2026-11-01  
Journal unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Prompt 0.1
<badge>TERMINÉ</badge>

- Décisions techniques : [docs/DECISIONS_TECHNIQUES_0.1.md](docs/DECISIONS_TECHNIQUES_0.1.md).
- Passation : [docs/PASSATION_0.1.md](docs/PASSATION_0.1.md).
- Pile Kotlin/Compose, Room, WorkManager; monorepo et noyau partagé; sept applications; variantes de build; conventions; IDs; bibliothèques/licences; versionnement et distribution privée par APK sont définis.
- Matrice cible : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.

## État du code
- Configuration Gradle actuellement présente : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26.
- Structure actuelle : `:app` (Kiosko), `:core:shared` et six modules `:apps:*`.
- Les valeurs de configuration seront alignées sur la matrice de référence lors de l'étape d'implémentation Gradle.
- Le build local et les tests Android ne font pas partie du livrable documentaire 0.1; ils seront réalisés dans les lots d'implémentation.

## Prochaine étape
Prompt 0.2 — schéma de données commun : migrations SQL préparées et relues, non appliquées; dictionnaire de données et structure locale `sync_queue`.

## Autorisations
- Accord écrit requis pour commencer le prompt 0.2.
- Accord écrit spécifique requis pour migration appliquée, mutation Supabase, CI, publication, déploiement ou dépense.
