# Kiosko

Famille de sept applications Android partageant un socle commun et un backend Supabase.

## Source normative et état courant
Les prompts et cahiers des charges versionnés sont la source normative. Le journal courant unique est [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Cadrage technique 0.1
- Livrable documentaire terminé : [docs/DECISIONS_TECHNIQUES_0.1.md](docs/DECISIONS_TECHNIQUES_0.1.md).
- Choix retenu : Android natif Kotlin/Compose, monorepo, sept modules indépendants et un socle partagé.
- Identifiants des sept applications conservés comme identifiants cibles.
- Référentiel proposé : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.
- Le code et les configurations n'ont pas été modifiés au prompt 0.1, qui impose un cadrage sans code et un accord écrit avant 0.2.

## État technique actuel
- Configuration réellement présente : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26.
- Modules Gradle : `:app` (Kiosko), `:core:shared` et six modules `:apps:*`.
- Le renommage cible uniforme `:apps:kiosko` est documenté mais non appliqué.
- Build Android et tests non exécutés.
- Aucun changement Supabase, CI ou déploiement dans le cadrage 0.1.

## Contraintes
- `main` uniquement; pas de branche/PR.
- Pas de CI, déploiement, dépense ni mutation Supabase sans autorisation explicite.
- Voir [ASSISTANT_EXECUTION_RULES.md](ASSISTANT_EXECUTION_RULES.md).
