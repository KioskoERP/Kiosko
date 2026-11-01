# Kiosko — Statut courant

Dernière réinitialisation de méthode : 2026-11-01
Source de vérité d'exécution : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md). Les statuts antérieurs sont historiques et ne doivent pas être réutilisés comme constats actuels sans revalidation.

## Verdict
**NON VERT / conformité non établie.** Les prompts et cahiers doivent être relus et tracés exigence par exigence avant de conclure.

## État connu, avec portée
- Structure Gradle : huit projets déclarés; inspection statique des huit configurations déjà effectuée.
- Compilation, tests, installation et fonctionnement Android : non exécutés/non prouvés dans le présent état.
- État Supabase précédemment observé : migrations 0001–0007, RLS sur 10 tables, Security Advisor sans alerte à cette observation; revalidation requise si une tâche backend dépend de l'état courant.
- Tests d'isolation avec deux utilisateurs Auth : non prouvés.
- Corpus SMS anonymisé réel : indisponible dans les éléments précédemment consultés; parser non validé sur corpus réel.

## Exécution
Consulter et mettre à jour uniquement le journal de [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md) pour les actions, preuves, résultats et blocages. Ne pas créer de verdicts concurrents dans ce fichier.

## Contraintes
- main uniquement; pas de branche/PR.
- pas de CI, déploiement, dépense ni mutation Supabase sans autorisation explicite.
- pas d'exigence ou de résultat inventé.
