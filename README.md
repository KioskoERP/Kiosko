# Kiosko

Famille de sept applications Android partageant le noyau commun et un backend Supabase.

## Étapes du socle commun
- **Prompt 0.1 — terminé :** [décisions techniques](docs/DECISIONS_TECHNIQUES_0.1.md) et [passation](docs/PASSATION_0.1.md). Pile Kotlin/Compose, monorepo, identifiants, bibliothèques, licences, versions et distribution privée directe par APK.
- **Prompt 0.2 — terminé :** [schéma commun et rapport](docs/EXECUTION_0.2_SCHEMA_DONNEES.md), [dictionnaire](docs/data-dictionary.md), [passation](docs/PASSATION_0.2.md). Trois migrations additives préparées mais non appliquées, 21 tables nouvelles, trois tables étendues, file locale sync_queue, ressources FR/EN et tests.
- **Prompt 0.3 — prochaine étape :** politiques RLS, fonctions d'aide, privilèges minimaux et tests d'isolation.

## Architecture et versions de référence
- Android natif Kotlin, Jetpack Compose, Room et WorkManager.
- Monorepo : :core:shared et sept applications Android autonomes.
- Distribution privée par APK.
- JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.
- Identifiants Android conservés : com.naxa.kiosko, com.naxa.bootik, com.naxa.zipple, com.naxa.services, com.naxa.cotiz, com.naxa.loyable, com.naxa.hotel.

## État du dépôt
La structure actuelle utilise :app (Kiosko), :core:shared et six modules :apps:*. Les versions Gradle présentes seront alignées avec la matrice de référence pendant la tranche d'implémentation Android.

Le journal unique est [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Contraintes d'intervention
- Branche main uniquement; aucune branche ni PR.
- Pas de CI, publication, déploiement, dépense ou mutation Supabase sans accord écrit spécifique.
- Les migrations 0.2 restent préparées et non appliquées.
- Voir [ASSISTANT_EXECUTION_RULES.md](ASSISTANT_EXECUTION_RULES.md).
