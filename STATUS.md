# Kiosko — Statut du projet

Dernière mise à jour : 2026-11-01

## Verdict global Prompt 0–1
**NON VERT — audit de conformité et preuves incomplets.** Prompt 0.1 est explicitement validé par le porteur; cela ne prouve pas que tous les livrables techniques des prompts 0–1 sont terminés.

## Vérifié
- Dépôt contient les prompts et cahiers des charges PDF.
- Fichiers de conception Prompt 0.2 présents : migrations `supabase/migrations/0001_shared_foundation.sql` à `0003_cross_cutting.sql`, `local-schema/sync_queue.sql`, `docs/data-dictionary.md`, `docs/localization-prompt-02.md`.
- Supabase project `fbdunsplvopdekniyfhx`: migrations 0001–0007 appliquées.
- RLS activée sur 10 tables publiques; Security Advisor vert après migration 0006.
- Migration 0007 ajoute les index de FK signalés et ajuste les policies.
- Android starter UI localisé avec ressources FR/EN (historique documenté dans CONTINUITY).

## Écarts/non verts (contradiction et raison)
1. **Documents périmés** : ancien statut disait migrations non appliquées/RLS à concevoir; contradictoire avec Supabase réel. Corrigé dans README/STATUS/CONTINUITY.
2. **Isolation tenant** : pas de preuve avec deux comptes Auth distincts. La base était vide; aucun test d'accès croisé ne peut être déclaré passé sans utilisateurs/jetons réels.
3. **Architecture Android** : `settings.gradle.kts` inclut bien `:app`, `:core:shared` et les six modules `:apps/*`. La matérialisation par inclusion est vérifiée; configuration des modules, dépendances et build restent non vérifiés.
4. **Prompt 0.2 / prompts 0–1** : audit exhaustif PDF ↔ cahier ↔ code ↔ test non terminé; aucune preuve de build Android exécuté dans cette session.
5. **Parser SMS/corpus** : différé faute de corpus anonymisé réel; ne pas inventer des tests représentatifs.

## Contraintes
- main uniquement; aucune CI, aucun déploiement, aucune dépense.
- solutions gratuites uniquement.
- aucune étape déclarée terminée sans preuve.

## Prochaine action
Auditer le contenu exact des PDF Prompt 0 et Prompt 1/cahier, établir une matrice de traçabilité, corriger les écarts réalisables, puis exécuter les vérifications locales disponibles sans CI ni déploiement.
