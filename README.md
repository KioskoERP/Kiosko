# Kiosko

Famille de sept applications Android indépendantes partageant une architecture, un noyau commun et un backend Supabase.

## Cadrage technique — Prompt 0.1
- **Terminé** : [décisions techniques](docs/DECISIONS_TECHNIQUES_0.1.md).
- **Terminé** : [fichier de passation](docs/PASSATION_0.1.md).
- Pile retenue : Android natif Kotlin, Jetpack Compose, Room et WorkManager.
- Architecture : monorepo, noyau `:core:shared`, sept APK spécialisés et variantes `dev`, `staging`, `prod`.
- Distribution : APK privés directs.
- Identifiants : les sept `applicationId` existants sont retenus.
- Versions de référence : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.

## État du dépôt
- Modules actuels : `:app` (Kiosko), `:core:shared`, `:apps:bootik`, `:apps:zipple`, `:apps:naxa-services`, `:apps:cotiz`, `:apps:loyable`, `:apps:naxa-hotel`.
- Identifiants actuels retenus : `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`.
- La configuration actuellement committée utilise encore AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35 et min SDK 26. La migration vers la matrice de référence est planifiée dans les tâches d'implémentation suivantes.
- Le journal unique est [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Contraintes d'intervention
- `main` uniquement, pas de branche/PR.
- Pas de CI, publication, déploiement, dépense ou mutation Supabase sans accord écrit spécifique.
- Le cadrage 0.1 est documentaire; le prompt 0.2 est l'étape suivante après accord.
- Voir [ASSISTANT_EXECUTION_RULES.md](ASSISTANT_EXECUTION_RULES.md).
