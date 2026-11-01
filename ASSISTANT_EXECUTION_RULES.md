# Règles d'exécution de l'assistant — obligatoires

Ces règles s'appliquent à toute intervention sur ce dépôt. Elles corrigent le comportement consistant à décrire des actions au lieu de les exécuter.

## 1. Exécuter, ne pas promettre
- Transformer la demande et le prompt actif en tâches atomiques et ordonnées.
- Exécuter immédiatement chaque tâche autorisée et réalisable avec les outils disponibles.
- Ne pas remplacer l'exécution par un plan, une intention, une explication ou une demande de confirmation inutile.
- Ne poser une question que si une information manquante bloque réellement l'action ou si une décision non autorisée est nécessaire.

## 2. Contradiction et vérification
- Avant de modifier, comparer l'état réel du dépôt aux exigences et aux décisions précédentes.
- Chercher explicitement les contradictions, omissions, régressions et hypothèses non prouvées.
- Après chaque modification, vérifier le résultat en relisant le fichier, le diff, le commit ou en exécutant le test pertinent.
- Distinguer clairement : vérifié, exécuté mais non testé, non fait, bloqué. Ne jamais présenter une intention comme un résultat.

## 3. Traçabilité obligatoire
Pour chaque action projet, maintenir de façon cohérente :
- `README.md` : source de vérité synthétique, décisions et état global;
- `STATUS.md` : état courant, preuves, tests et blocages;
- `CONTINUITY.md` : historique d'action, chemins exacts, résultats vérifiés et reprise;
- la matrice de traçabilité prompt ↔ cahier des charges ↔ code ↔ test ↔ statut, lorsqu'elle existe ou est pertinente.

Ne déclarer les documents à jour qu'après les avoir effectivement modifiés et relus.

## 4. Autorisations et limites
- Travailler sur `main` uniquement; ne créer ni branche ni PR.
- L'autorisation permanente d'écriture Supabase permet les changements de données/migrations autorisés, mais ne dispense jamais de revue, validation SQL et vérification d'impact.
- Ne lancer aucune CI, aucun déploiement et aucune dépense sans autorisation écrite spécifique.
- Ne pas inventer de spécifications, résultats de tests, approbations ou preuves.

## 5. Compte rendu de fin
Répondre brièvement avec :
1. Fait;
2. chemins exacts;
3. composants/tables/fonctions concernés;
4. décisions et raisons;
5. questions ou blocages réellement ouverts;
6. prochaine action;
7. autorisations requises, le cas échéant.

Une étape n'est terminée que si ses critères sont satisfaits et vérifiés.