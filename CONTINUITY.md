# Kiosko — Continuité

Dernière mise à jour : 2026-11-01

## Source de vérité
Le journal d'exécution unique est [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md). README.md et STATUS.md le résument.

## État 0.1
- Prompt source : `Prompt/Prompts_00_Socle_commun.pdf` dans le dépôt; texte source disponible dans l'archive fournie.
- Cadrage documentaire livré : `docs/DECISIONS_TECHNIQUES_0.1.md`.
- Rapport d'exécution : `docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md`.
- Choix : Kotlin natif/Jetpack Compose, monorepo, noyau partagé, sept modules autonomes, identifiants Android existants conservés.
- Version cible proposée : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, SDK compile/target 36, minSdk 26.
- Configuration existante non encore migrée : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, minSdk 26.
- Aucun code/configuration, build, test, migration ou ressource distante modifiés à 0.1, conformément au prompt (cadrage sans code).

## Reprise
1. Obtenir les réponses aux questions de distribution, identifiants et minSdk consignées dans le document de décisions.
2. Attendre l'accord écrit du porteur pour passer au prompt 0.2.
3. Exécuter 0.2 : préparer le schéma/migrations/dictionnaire, sans appliquer les migrations.
4. Après chaque action autorisée, corriger l'écart dans le même lot et actualiser le journal unique.

## Contraintes
- Dépôt `KioskoERP/Kiosko`, branche `main` uniquement.
- Pas de branche/PR, CI, déploiement, dépense ou mutation Supabase sans autorisation explicite.
- Aucun code avant l'accord requis par le prompt 0.1.
