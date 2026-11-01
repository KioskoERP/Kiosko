# Kiosko — Document de continuité

Dernière mise à jour : 2026-11-01

## Règle prioritaire
Consulter les prompts et cahiers pertinents avant toute action projet. Après chaque action, actualiser README.md, STATUS.md et CONTINUITY.md. Ne jamais annoncer une vérification non effectuée.

## Dépôt et contraintes
- Dépôt privé : https://github.com/KioskoERP/Kiosko
- Branche autorisée : main uniquement; pas de branche ni PR.
- Aucune CI, migration appliquée, déploiement ou dépense sans accord explicite écrit.

## Décisions confirmées
- Prompt 0.1 validé explicitement par le porteur.
- Android natif Kotlin et monorepo à socle partagé pour les sept apps.
- Prompt 0.2 démarré; fichiers SQL de conception non appliqués.

## Actions exécutées dans cette session
- Corrigé MainActivity.kt : chaînes UI remplacées par stringResource.
- Ajouté app/src/main/res/values/strings.xml (FR) et app/src/main/res/values-en/strings.xml (EN).
- Commits GitHub retournés : 0edcf7e6a99002a602c9b9efe52016206adadbcc, ea9ef56c8c271f9c0f29cafdf2aa59989fe45d35, ea7c650e226dd55ea7e6925e3adaeedb47027339.
- Vérification build Android non exécutée; conformité globale non validée.

## Limites et reprise
1. Revoir les fichiers Prompt 0.2 contre tous les prompts et cahiers.
2. Compléter les entités manquantes et la matrice RLS; valider SQL localement.
3. Prompt 0.3 après revue/correction de 0.2.
4. Parser SMS et corpus de tests différés jusqu'à réception d'un corpus anonymisé réel.
5. Les sept modules applicatifs ne sont pas encore implémentés.

## Passation
1. Fait : correction de localisation du starter UI et ressources FR/EN ajoutées.
2. Fichiers : app/src/main/java/com/kiosko/MainActivity.kt; app/src/main/res/values/strings.xml; app/src/main/res/values-en/strings.xml.
3. Éléments : écran starter, ressources nom/description/statut/action.
4. Décision : aucune chaîne visible codée en dur dans cet écran; navigation reste non spécifiée.
5. Questions ouvertes : architecture de navigation et revue complète 0.2/0.3.
6. Prochaine étape : audit/correction exhaustive du Prompt 0.2 et mise à jour synchronisée des trois documents.
7. Approbations : migrations distantes, CI, déploiement et dépenses toujours interdites sans accord écrit.

Étape non terminée. Ne pas passer au Prompt 0.3 avant validation du 0.2.

## Mesure corrective comportementale (2026-11-01)
- Créé à la racine `ASSISTANT_EXECUTION_RULES.md` : règles obligatoires d'exécution, contradiction, vérification, traçabilité, autorisations et compte rendu.
- README.md référencie désormais ces règles; STATUS.md consigne la mesure et les commits.
- Preuves : `37b528e2cf37b5a52a92559e1fa7a80361d95e8b` (règles), `c80640f0d4f3b443d51283467230158488628f10` (README), `0bec153ffeccf8fa710a3174962d5e8f38a5ce75` (STATUS).
- Limite vérifiée : écrire une règle ne garantit pas son application; la preuve attendue est son respect sur chaque action suivante, avec fichiers/test/commit consultables.
- Prochaine reprise : avant toute action projet, lire `ASSISTANT_EXECUTION_RULES.md`, exécuter le prompt actif, vérifier et mettre à jour les trois documents.
