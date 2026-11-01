# Kiosko — Statut courant

Dernière mise à jour : 2026-11-01  
Source d'état unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Verdict global
**NON VERT / conformité fonctionnelle non établie.** Le cadrage 0.1 est terminé sur le plan documentaire; la construction fonctionnelle du socle reste à exécuter prompt par prompt.

## Étape 0.1 — terminée documentairement
- Décisions techniques : [docs/DECISIONS_TECHNIQUES_0.1.md](docs/DECISIONS_TECHNIQUES_0.1.md).
- Rapport de livraison : [docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md](docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md).
- Kotlin natif/Compose et monorepo retenus; conventions, identifiants, bibliothèques/licences et matrice de versions décrits.
- Code/configuration volontairement non modifiés : le prompt 0.1 interdit le code et exige un accord écrit avant le prompt 0.2.

## Configuration réellement présente
- AGP 8.10.1, Kotlin 2.1.20.
- compileSdk/targetSdk 35; minSdk 26.
- Projets Gradle : `:app`, `:core:shared` et six modules `:apps:*`.
- Ces valeurs sont l'état existant, non la matrice cible proposée en 0.1.
- Build, tests, installation sur appareil et fonctionnement SMS : non exécutés dans l'étape 0.1.

## Points ouverts
- Choisir le canal de distribution (Google Play, APK privé direct, ou les deux) pour préparer la conformité des permissions SMS.
- Confirmer les identifiants Android existants et minSdk 26 avant publication.
- Prompt 0.2 attend l'accord écrit; ses migrations devront rester non appliquées.

## Contraintes
- `main` uniquement; pas de branche/PR.
- Pas de CI, déploiement, dépense ni mutation Supabase sans autorisation écrite spécifique.
- Aucun résultat de build/test ou conformité fonctionnelle ne sera inventé.
