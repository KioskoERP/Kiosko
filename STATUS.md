# Kiosko — Statut courant

Mise à jour : 2 novembre 2026  
Journal unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Livrables terminés

### Prompt 0.1 — Cadrage technique
- Terminé. [Décisions](docs/DECISIONS_TECHNIQUES_0.1.md) et [passation](docs/PASSATION_0.1.md).
- Kotlin natif/Compose, monorepo, sept applications, identifiants, bibliothèques/licences, versions et distribution privée par APK.

### Prompt 0.2 — Schéma de données commun
- Terminé. [Rapport](docs/EXECUTION_0.2_SCHEMA_DONNEES.md), [dictionnaire](docs/data-dictionary.md), [revue](docs/review-prompt-02.md), [passation](docs/PASSATION_0.2.md).
- Trois migrations additives préparées, 21 tables nouvelles, trois tables existantes étendues, sync_queue locale et ressources FR/EN.
- Tests locaux : 15/15 réussis.
- Migrations non appliquées au projet Supabase distant.

### Prompt 0.3 — Sécurité des données et règles RLS
- Terminé. [Rapport](docs/EXECUTION_0.3_SECURITE_RLS.md), [revue](docs/review-prompt-03.md), [passation](docs/PASSATION_0.3.md).
- Migration additive préparée; 33 tables sous RLS et 35 policies.
- 27 helpers privés SECURITY DEFINER avec search_path verrouillé; deux wrappers RPC publics SECURITY INVOKER.
- Rôles et portées tenant/point de vente, exclusions admin/commercial/partenaire, tolérance abonnement et déclaration de paiement.
- Modèle local : 15/15 tests réussis; contrôles statiques : 19/19 au vert.
- Huit scénarios SQL PostgreSQL préparés avec ROLLBACK final, destinés à une base locale jetable.
- Migration 0.3 non appliquée à la base distante.

## État de configuration Android
La configuration actuelle est encore AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26. La matrice de référence du prompt 0.1 sera appliquée dans la tranche de construction Android.

## Prochaine étape
**Prompt 0.4 — Provisionnement administrateur et authentification.** Relier Auth, profiles, users, organization_members et user_roles, en assurant le provisionnement par l'administration et l'absence de libre-inscription.

## Autorisations
- main uniquement; pas de branche/PR.
- Pas de CI, publication, déploiement, dépense ni mutation Supabase distante sans accord écrit spécifique.
- Migrations 0.2 et 0.3 préparées dans GitHub, non appliquées.
