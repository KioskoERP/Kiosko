# Kiosko — Statut du projet

Dernière mise à jour : 2026-11-01

**Règle permanente :** toute IA/intervenant doit consulter les prompts et cahiers des charges pertinents avant chaque réponse/action de projet et s’y conformer strictement. Après chaque réponse/action, actualiser `README.md`, `STATUS.md` et `CONTINUITY.md` sur `main`. Voir `CONTINUITY.md` pour la procédure complète.

## État actuel
**Phase :** socle initial présent, conformité au prompt non encore auditée.

## Réalisé
- Dépôt privé `KioskoERP/Kiosko`, branche `main`.
- Configuration Gradle Android minimale.
- Module `app`, manifeste Android et écran Compose de démarrage générique.
- Documents de continuité et règles de travail ajoutés.

## Non vérifié / non réalisé
- Lecture et extraction complète du canevas des prompts Kiosko.
- Audit de conformité du socle actuel aux prompts et au cahier des charges.
- Implémentation des fonctionnalités métier.
- Build et tests Android.
- Configuration Supabase, migrations et déploiement (non autorisés à ce stade).

## Prochaine étape
Lire intégralement `Prompt/Prompts_00_Socle_commun.pdf`, `Prompt/Prompts_01_Kiosko.pdf` et `Cahiers de charge/Cahier_des_charges_01_Kiosko.pdf`; produire un plan fidèle au canevas, puis auditer le code existant.

## Contraintes
- Seulement `main`; pas de branche ni PR.
- Pas de CI, migration, déploiement ou frais sans autorisation explicite.
- Les prompts et cahiers des charges sont la source de vérité prioritaire.
