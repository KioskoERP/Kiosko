# Kiosko

Famille de sept applications Android partageant un socle commun et un backend Supabase.

## Source de vérité
Les prompts et cahiers des charges versionnés dans le dépôt sont prioritaires. Après chaque action projet, maintenir README.md, STATUS.md et CONTINUITY.md.

## Décisions
- Prompt 0.1 : validé explicitement par le porteur.
- Architecture retenue au cadrage : Android natif Kotlin, monorepo avec socle partagé et sept applications.
- Branche de travail autorisée : main uniquement; aucun PR/branche.

## État actuel — Prompt 0.2
Livrables de conception ajoutés : trois migrations PostgreSQL ordonnées, schéma SQLite sync_queue, dictionnaire de données et convention FR/EN. **Brouillons non validés par exécution SQL et non appliqués à Supabase.** Voir STATUS.md.

## Contraintes
- Aucune CI, migration appliquée, déploiement ou dépense sans accord écrit explicite.
- Parser SMS et tests corpus reportés jusqu'à disponibilité d'un corpus anonymisé réel.
- Ne pas déclarer une étape terminée avant revue et vérification.

## Règles d'exécution
Les règles obligatoires de travail de l'assistant sont définies dans [`ASSISTANT_EXECUTION_RULES.md`](ASSISTANT_EXECUTION_RULES.md) : exécution directe des tâches autorisées, contrôle par contradiction, vérification par preuve et mise à jour synchronisée des documents de suivi.
