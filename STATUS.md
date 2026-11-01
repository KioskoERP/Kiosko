# Kiosko — Statut du projet

Dernière mise à jour : 2026-11-01

## Phase actuelle
**Prompt 0.2 — schéma commun : livrables de conception déposés; revue et validation technique en attente.**

## Vérifié dans le dépôt
- Prompt 0.1 explicitement validé par le porteur.
- Ajout dans ce commit :
  - `supabase/migrations/0001_shared_foundation.sql`
  - `supabase/migrations/0002_subscriptions_payments.sql`
  - `supabase/migrations/0003_cross_cutting.sql`
  - `local-schema/sync_queue.sql`
  - `docs/data-dictionary.md`
  - `docs/localization-prompt-02.md`
- README, STATUS et CONTINUITY réconciliés pour refléter l'état réel.

## Non effectué / non validé
- SQL non exécuté contre PostgreSQL/Supabase; migrations non appliquées.
- Aucun test automatisé SQL réalisé.
- RLS et matrice de permissions restent à concevoir dans Prompt 0.3; les tables ne sont pas prêtes pour production.
- Corpus SMS anonymisé non fourni; parser et tests corpus restent différés.

## Prochaine étape
Revue du Prompt 0.2 contre les prompts/cahiers pertinents, correction des relations et contraintes, puis validation SQL locale sans connexion à Supabase. Ne pas passer au Prompt 0.3 avant feu vert explicite.

## Contraintes permanentes
- main uniquement; pas de branche/PR.
- aucune CI, migration appliquée, déploiement ou dépense sans autorisation écrite.

## Mesure corrective — comportement d'exécution
- Règles codifiées dans `ASSISTANT_EXECUTION_RULES.md` à la racine.
- Exigence : exécuter les actions autorisées, vérifier les résultats, distinguer faits/non-tests/blocages, et maintenir README/STATUS/CONTINUITY après chaque action.
- Preuve initiale : commit `37b528e2cf37b5a52a92559e1fa7a80361d95e8b` (règles), puis commit `c80640f0d4f3b443d51283467230158488628f10` (README).
- État : règle écrite dans le dépôt; son respect dans les futures tâches reste à démontrer par exécution et preuves, pas par déclaration.
