# Kiosko — État d'exécution unique

Mise à jour : 1 novembre 2026  
Référentiel normatif : prompts 00–07 et cahiers des charges 01–07.  
Journal de travail unique sur la branche main.

## Objectif
Construire et livrer les sept applications Android avec un noyau commun et un backend Supabase partagé, en conservant des preuves et des passations à chaque étape.

## Règles actives
- Dépôt KioskoERP/Kiosko, branche main uniquement; aucune branche ni PR.
- Pas de CI, publication, déploiement, dépense ni mutation Supabase à distance sans accord écrit spécifique.
- Les migrations d'un prompt indiquées « non appliquées » restent des fichiers préparés dans le dépôt.
- Une anomalie détectée devient une action de correction dans le périmètre autorisé; elle ne remplace pas l'exécution.

## État d'architecture
- Modules actuels : :app (Kiosko), :core:shared et six modules :apps:*.
- Configuration Android présente : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26.
- Cadrage 0.1 : Kotlin natif/Compose, monorepo, sept applications, Room/WorkManager, distribution privée par APK; matrice de référence JDK 17 / Gradle 9.6.0 / AGP 9.5.0 / Kotlin 2.4.21 / SDK 36 / min SDK 26.

## Journal d'exécution
| ID | Action | État | Livrable |
|---|---|---|---|
| RESET-001 | Fixer prompts/cahiers comme sources normatives | Terminé | Ce journal |
| RESET-002 | Inventorier les documents 00–07 et cahiers 01–07 | Terminé | docs/MATRICE_TRAÇABILITE_INITIALE.md |
| 0.1 | Choix de pile, structure monorepo, conventions, IDs, bibliothèques/licences, versions et distribution | **Terminé** | docs/DECISIONS_TECHNIQUES_0.1.md |
| 0.1-HO | Passation du cadrage technique | **Terminé** | docs/PASSATION_0.1.md |
| 0.2 | Schéma de données commun, migrations ordonnées, dictionary, sync_queue et textes FR/EN | **Terminé — migrations préparées non appliquées** | docs/EXECUTION_0.2_SCHEMA_DONNEES.md |
| 0.2-HO | Fichier de passation du schéma | **Terminé** | docs/PASSATION_0.2.md |
| 0.3 | Règles de sécurité et RLS par portée | Prochaine étape | — |

## État détaillé du Prompt 0.2
- Trois migrations additives : 20261101130000, 20261101130100, 20261101130200.
- 21 nouvelles tables et trois tables existantes étendues (organizations, plans, subscriptions).
- Dix tables historiques conservées, sans suppression ni réécriture d'historique.
- Les nouvelles tables ont RLS activée et privilèges anon/authenticated révoqués; Prompt 0.3 apportera les GRANT minimaux et policies explicites.
- File locale SQLite/Room sync_queue livrée.
- Dictionnaire, catalogue de messages et ressources FR/EN livrés.
- Tests locaux : 15/15 réussis (8 SQLite et 7 contrôles structurels/XML/dictionnaire); détails dans docs/RESULTATS_TESTS_0.2.md.
- Script de contrat PostgreSQL livré dans supabase/tests/2026110113_prompt_02_schema_contract.sql pour recette locale PostgreSQL.
- Aucun changement de schéma ou de données n'a été appliqué au projet Supabase distant.

## Prochaine action
Prompt 0.3 — helpers de sécurité, droits de table précis, RLS par utilisateur/organisation/point de vente, et tests SQL d'accès autorisé/refusé. Les trois migrations du Prompt 0.2 doivent être appliquées seulement sur instruction écrite distincte.
