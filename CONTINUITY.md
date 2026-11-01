# Kiosko — Document de continuité

Dernière mise à jour : 2026-11-01

## Règle permanente prioritaire
Avant chaque réponse ou action concernant ce projet, consulter les prompts et cahiers des charges versionnés dans le dépôt. Ils sont la source de vérité; suivre leur canevas et leurs instructions strictement. Ne pas improviser de fonctionnalités, architecture, écrans, ordre de travail ou décisions qui ne sont pas justifiés par ces documents.

Pour chaque réponse/action de travail concernant le projet, mettre à jour sur `main` ce document, `README.md` et `STATUS.md`, afin de préserver une continuité vérifiable.

## Dépôt et branche
- Dépôt privé : https://github.com/KioskoERP/Kiosko
- Branche autorisée : `main`
- Aucun branchement, PR, CI, migration ou déploiement sans instruction explicite distincte.
- Aucun frais sans autorisation explicite.

## Sources du projet présentes dans le dépôt
- `Prompt/Prompts_00_Socle_commun.pdf`
- `Prompt/Prompts_01_Kiosko.pdf`
- `Cahiers de charge/Cahier_des_charges_01_Kiosko.pdf`
- Logos dans `Logo/`
- Les prompts/cahiers des six autres applications sont également versionnés; le projet global prévoit sept applications individuelles avec un backend partagé.

## Historique vérifié
- Dépôt initial privé créé avec `README.md` et `.gitignore`.
- Un premier socle Android générique a été ajouté sur `main` : fichiers Gradle, manifeste Android et écran Compose minimal.
- Ce socle n’a pas encore été vérifié contre le canevas complet des prompts; il doit être audité et aligné avant de construire les fonctionnalités.
- Aucun build Android n’a été exécuté ou confirmé.
- Aucune configuration Supabase, migration, CI ou déploiement n’a été réalisé.

## Reprise obligatoire
1. Lire intégralement le prompt commun puis le prompt Kiosko et le cahier des charges Kiosko.
2. Extraire le canevas exact, les contraintes, les étapes, l’architecture, les écrans et les critères de validation.
3. Comparer le socle existant aux documents et corriger les écarts sans extrapolation.
4. Mettre à jour `README.md`, `STATUS.md` et ce document sur `main`.
5. Vérifier les modifications et rapporter honnêtement les résultats, limites et étapes suivantes.
