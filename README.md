# Kiosko

Famille de sept applications Android partageant un socle commun et un backend Supabase.

## Source de vérité
Les prompts et cahiers des charges versionnés dans le dépôt sont prioritaires. Après chaque action projet, maintenir README.md, STATUS.md et CONTINUITY.md.

## Décisions
- Prompt 0.1 : validé explicitement par le porteur.
- Architecture cible : Android natif Kotlin, monorepo avec socle partagé et sept applications.
- Branche autorisée : main uniquement; aucun PR/branche.
- Solutions gratuites uniquement; aucune CI, déploiement ni dépense sans autorisation explicite.

## État vérifié
- Supabase : migrations 0001–0007 appliquées au projet `fbdunsplvopdekniyfhx`.
- RLS activée sur les 10 tables publiques; Security Advisor vert après déplacement des helpers RLS dans `private`.
- Performance Advisor : clés étrangères signalées indexées; avis d'index inutilisés à réévaluer après trafic réel.
- Tests d'isolation inter-organisations avec deux vrais comptes Auth : **non exécutés / non prouvés**.
- Prompt 0.2 : fichiers de conception présents, audit complet contre PDF et validation technique non terminés.
- Architecture Gradle actuellement inclut uniquement `:app`; le monorepo à 7 apps + socle partagé n'est donc pas encore matérialisé.

## Blocages et prochaines étapes
Voir `STATUS.md` et `CONTINUITY.md`. Ne pas déclarer Prompt 0–1 verts tant que les exigences du PDF, l'architecture cible et les tests pertinents ne sont pas vérifiés.

## Règles d'exécution
Les règles obligatoires de travail sont définies dans [`ASSISTANT_EXECUTION_RULES.md`](ASSISTANT_EXECUTION_RULES.md).
