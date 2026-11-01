# Kiosko — Continuité

Mise à jour : 2 novembre 2026  
Source unique : [docs/EXECUTION_BASELINE.md](docs/EXECUTION_BASELINE.md).

## Étapes terminées

### Prompt 0.1 — Cadrage technique
- Décisions : docs/DECISIONS_TECHNIQUES_0.1.md.
- Passation : docs/PASSATION_0.1.md.
- Kotlin natif/Compose, monorepo, noyau partagé, sept APK, distribution privée directe.

### Prompt 0.2 — Schéma de données commun
- Rapport : docs/EXECUTION_0.2_SCHEMA_DONNEES.md.
- Passation : docs/PASSATION_0.2.md.
- Dictionnaire : docs/data-dictionary.md.
- Trois migrations additives, 21 tables nouvelles, trois tables étendues, sync_queue SQLite, ressources FR/EN.
- Tests locaux : 15/15 réussis.
- Script contrat PostgreSQL préparé; migration non appliquée.

### Prompt 0.3 — Sécurité / RLS
- Migration : supabase/migrations/20261101130300_prompt_03_security_rls.sql.
- Scénarios PostgreSQL : supabase/tests/2026110113_prompt_03_rls_scenarios.sql.
- Tests modèle : local-schema/tests/test_prompt_03_policy_matrix.py (15/15 réussis).
- Contrats statiques : local-schema/tests/test_prompt_03_rls_structure.py.
- Rapport : docs/EXECUTION_0.3_SECURITE_RLS.md.
- Revue : docs/review-prompt-03.md.
- Passation : docs/PASSATION_0.3.md.
- Tables nouvelles : client_outlets et payment_claims.
- Colonnes : grace_days, outlet_id, payment_acknowledged_at/by.
- 33 tables sous RLS, 35 policies; 27 fonctions privées definer search_path vide; deux wrappers publics invoker.
- Le bouton « J'ai payé » crée une déclaration et un audit, pas un paiement confirmé.
- Huit scénarios SQL avec fixtures et ROLLBACK; migration préparée, non appliquée au projet distant.
- Matrice locale : 15/15 tests réussis; contrôles statiques : 19/19 au vert.
- Le statut d'envoi des notifications reste serveur; le client ne renseigne que read_at/action_done_at.
- Ressources FR/EN avec 56 clés identiques chacune.

## Décisions de sécurité et de compatibilité
- Les droits proviennent des affectations server-side user_roles; aucune métadonnée utilisateur mutable n'est une source d'autorisation.
- Parent/owner/org_admin voit les points de sa propre organisation; manager limité au point attribué; operator écrit uniquement dans son point; viewer lecture seule.
- Platform admin accède aux abonnements et agrégats, jamais aux détails transactionnels; commercial/partenaire ne voient aucune transaction.
- L'abonnement conditionne la lecture/écriture; le délai de tolérance est configurable.
- Au-delà de la tolérance, seules la récupération d'abonnement et la déclaration « J'ai payé » restent accessibles au parent/org_admin et manager affecté.
- Les privilèges par défaut des nouveaux objets sont fermés; les futurs GRANT doivent être explicites.

## Reprise recommandée
**Prompt 0.4 — Provisionnement administrateur et authentification.** Créer/relier les utilisateurs Auth, profils, annuaire users et affectations de rôle à partir du flux d'administration; vérifier qu'aucun libre-enregistrement n'est possible.

## Autorisations
- Les migrations 0.2 et 0.3 sont présentes dans GitHub mais non appliquées à Supabase.
- Toute application distante de migration, mutation Supabase, CI, publication, déploiement ou dépense requiert un accord écrit spécifique.
- Dépôt main uniquement; aucune branche ni PR.
