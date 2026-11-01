# Kiosko — Continuité

Mise à jour : 2026-11-01  
Référence unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Étape terminée
**Prompt 0.1 — Cadrage technique et structure du projet.**
- Décisions : `docs/DECISIONS_TECHNIQUES_0.1.md`.
- Passation : `docs/PASSATION_0.1.md`.
- Rapport : `docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md`.
- Matrice : `docs/MATRICE_TRAÇABILITE_INITIALE.md`.

## Architecture retenue
- Android natif Kotlin + Jetpack Compose, Room et WorkManager.
- Un monorepo avec `:core:shared` et sept modules d'application autonomes.
- Variantes `dev`, `staging`, `prod`; types de build `debug`, `release`.
- Distribution privée directe par APK.
- Identifiants : `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`.
- Versions de référence : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, SDK compile/target 36 et min SDK 26.
- Sécurité projet : aucun PIN/OTP ne doit être lu, conservé, transmis ou affiché; les SMS qui en contiennent sont ignorés.

## État actuel du build
Les fichiers Gradle committés sont encore configurés sur AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35 et min SDK 26. La matrice cible est définie; son application et la construction locale sont des tâches d'implémentation ultérieures.

## Reprise
1. Recevoir l'accord écrit du porteur pour le prompt 0.2.
2. Préparer le schéma PostgreSQL commun, les migrations ordonnées non appliquées, `sync_queue` et le dictionnaire de données.
3. Faire relire les migrations localement puis remettre le fichier de passation du prompt 0.2.

## Limites
Travail sur `main`; pas de branche/PR. Aucune CI, publication, déploiement, dépense ni mutation distante sans autorisation écrite spécifique.
