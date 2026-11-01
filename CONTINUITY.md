# Kiosko — Continuité

Dernière réinitialisation de méthode : 2026-11-01

## Source de vérité
Le tableau courant et le journal d'exécution sont dans [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md). README.md et STATUS.md sont des résumés; ils ne doivent pas contenir des états divergents. Les anciens comptes rendus sont historiques jusqu'à revalidation.

## Dépôt et contraintes
- Dépôt : KioskoERP/Kiosko; branche main uniquement.
- Pas de branche, PR, CI, déploiement ou dépense non autorisés.
- Projet Supabase : fbdunsplvopdekniyfhx. Aucune mutation distante sans autorisation explicite.
- Les prompts et cahiers des charges versionnés sont la source normative.

## Base de départ
- Structure Gradle déclarée : :app, :core:shared et six modules :apps:*.
- Inspection statique des configurations Gradle déjà effectuée; compilation/tests non prouvés.
- État Supabase antérieurement observé : migrations 0001–0007, RLS sur 10 tables; revalider lorsque nécessaire.
- Conformité exhaustive des prompts/cahiers : à reconstruire depuis les documents normatifs.

## Reprise
1. Inventorier et lire les sources normatives.
2. Établir les exigences et priorités de livraison dans le journal unique.
3. Inspecter, corriger, tester et mettre à jour la preuve par lot.
4. Terminer par un état bref : fait, preuve, échec/non exécuté, blocage.
