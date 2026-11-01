# Kiosko

Famille de sept applications Android partageant un socle commun et un backend Supabase.

## Source normative et état courant
Les prompts et cahiers des charges versionnés dans le dépôt sont la source normative. Le tableau d'exécution courant unique est [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md). Les anciens rapports sont historiques et ne valent preuve d'état actuel qu'après revalidation.

## Décisions et contraintes
- Prompt 0.1 : validation explicite rapportée; les livrables techniques restent à vérifier contre les sources.
- Architecture cible : Android natif Kotlin, monorepo avec socle partagé et sept applications.
- Branche autorisée : main uniquement; aucun PR/branche.
- Aucune CI, déploiement, dépense ni mutation Supabase sans autorisation explicite.

## État de référence
- Structure Gradle déclarée : :app, :core:shared et six modules :apps:*.
- Inspection statique des huit fichiers Gradle : effectuée; compilation/tests non prouvés.
- Migrations Supabase 0001–0007 et RLS sur 10 tables : état antérieurement observé, à revalider si une tâche backend en dépend.
- Conformité détaillée aux prompts/cahiers : en reconstruction depuis les sources normatives; ne pas reprendre les anciens verdicts sans preuve.

## Règles
Voir [ASSISTANT_EXECUTION_RULES.md](ASSISTANT_EXECUTION_RULES.md). Après chaque lot, mettre à jour le tableau unique et ce résumé.
