# Kiosko — Statut courant

Mise à jour : 1 novembre 2026  
Journal unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Livrables terminés

### Prompt 0.1 — Cadrage technique
- **Terminé.** [Décisions](docs/DECISIONS_TECHNIQUES_0.1.md) et [passation](docs/PASSATION_0.1.md).
- Kotlin natif/Compose, monorepo et noyau partagé, sept applications, identifiants Android, bibliothèques/licences, versions et distribution privée par APK.

### Prompt 0.2 — Schéma de données commun
- **Terminé.** [Rapport](docs/EXECUTION_0.2_SCHEMA_DONNEES.md), [dictionnaire](docs/data-dictionary.md), [revue](docs/review-prompt-02.md) et [passation](docs/PASSATION_0.2.md).
- Trois migrations additives, 21 nouvelles tables, trois tables existantes étendues, file SQLite/Room, ressources FR/EN.
- Tests locaux : **14/14 réussis**.
- Script de contrat PostgreSQL livré pour la recette locale.
- Migrations non appliquées au projet distant.

## État de configuration Android
La configuration actuelle est encore AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26. La matrice de référence du prompt 0.1 est documentée et sera appliquée dans la tranche de construction Android.

## Prochaine étape
**Prompt 0.3 — Sécurité des données et règles RLS.** Ajouter les helpers, les privilèges SQL minimums, les politiques par rôle/organisation/point de vente, l'accès admin en agrégé et les tests d'autorisation.

## Contraintes
- main uniquement; pas de branche/PR.
- Pas de CI, publication, déploiement, dépense ni mutation Supabase à distance sans accord écrit spécifique.
- Les migrations 0.2 restent des fichiers préparés, non appliqués.
