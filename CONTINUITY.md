# Kiosko — Document de continuité

Dernière mise à jour : 2026-11-01

## Règle permanente prioritaire — obligatoire pour toute IA / tout intervenant
Cette instruction s’adresse à chaque IA, assistant ou personne qui reprend le projet : **avant chaque réponse, décision ou action concernant le projet, consulter les prompts et cahiers des charges pertinents dans le dépôt, puis s’y conformer strictement.** Ces documents sont la source de vérité prioritaire. Respecter leur canevas, leur ordre, leurs contraintes et leurs critères; ne pas improviser, extrapoler, substituer des choix personnels ou contredire leurs exigences. Si un document pertinent n’a pas été lu ou si une exigence est ambiguë, le signaler et suspendre toute décision qui dépendrait d’une supposition.

**Après chaque réponse ou action liée au projet**, mettre à jour sur `main` les trois documents de pilotage : `CONTINUITY.md`, `README.md` et `STATUS.md`. Consigner les faits vérifiés, décisions autorisées, changements réalisés, vérifications effectuées et prochaines étapes, afin que toute IA/intervenant puisse reprendre sans perdre le fil. Ne jamais déclarer une lecture, modification, vérification ou réussite qui n’a pas réellement eu lieu.

## Dépôt et branche
- Dépôt privé : https://github.com/KioskoERP/Kiosko
- Branche autorisée : `main` uniquement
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
1. Lire intégralement le prompt commun puis le prompt de l’application concernée et son cahier des charges.
2. Extraire et suivre le canevas exact, les contraintes, les étapes, l’architecture, les écrans et les critères de validation.
3. Comparer l’état réel du dépôt aux documents et corriger les écarts sans extrapolation.
4. Avant de conclure chaque réponse/action de projet, actualiser `README.md`, `STATUS.md` et `CONTINUITY.md` sur `main`.
5. Vérifier les modifications et rapporter honnêtement les résultats, limites et étapes suivantes.
