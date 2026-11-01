# Kiosko — Document de continuité

Dernière mise à jour : 2026-11-01

## Règle prioritaire
Lire les prompts/cahiers pertinents, agir sur main, vérifier chaque changement, puis synchroniser README.md, STATUS.md et CONTINUITY.md. Distinguer vérifié, non testé et bloqué.

## Dépôt et contraintes
- Dépôt privé : https://github.com/KioskoERP/Kiosko
- Branche autorisée : main uniquement; pas de branche ni PR.
- Aucune CI, aucun déploiement, aucune dépense; solutions gratuites uniquement.
- Supabase : projet `fbdunsplvopdekniyfhx`.

## État technique vérifié
- Prompt 0.1 explicitement validé par le porteur.
- Android natif Kotlin; décision cible monorepo avec socle partagé + 7 apps.
- **Gradle inclut statiquement huit projets** : `:app`, `:core:shared` et `:apps:bootik`, `:apps:zipple`, `:apps:naxa-services`, `:apps:cotiz`, `:apps:loyable`, `:apps:naxa-hotel`. L'ancien énoncé « seulement :app » était périmé.
- Inspection des huit fichiers `build.gradle.kts` : chaque application déclare Android/Kotlin/Compose, namespace et applicationId propres, et dépend de `:core:shared`; compileSdk/targetSdk 35, minSdk 26. Le socle est un module Android library Compose.
- **Non vérifié** : compilation Gradle, résolution des dépendances, tests unitaires/instrumentés, installation et comportement runtime.
- Supabase migrations 0001–0007 appliquées; RLS active sur 10 tables.
- Security Advisor vert après migration 0006; migration 0007 ajoute index FK et ajuste les policies.
- Tests tenant avec deux vrais comptes Auth non exécutés; pas de preuve d'isolation bout-en-bout.
- Starter UI localisé : MainActivity utilise `stringResource`; ressources FR/EN ajoutées (commits antérieurs : 0edcf7e6a99002a602c9b9efe52016206adadbcc, ea9ef56c8c271f9c0f29cafdf2aa59989fe45d35, ea7c650e226dd55ea7e6925e3adaeedb47027339).

## Contradictions corrigées dans la documentation
Les anciens statuts indiquaient migrations non appliquées/RLS à concevoir. Cela était faux au regard de l'état Supabase actuel. La contradiction Gradle est maintenant corrigée dans les documents : l'inclusion des huit projets est vérifiée, pas leur compilation.

## Écarts à traiter
1. Lire et tracer précisément les exigences des PDF Prompt 0, Prompt 1 et cahier Kiosko.
2. Exécuter build/tests locaux gratuits sur le monorepo.
3. Auditer le contenu et la conformité fonctionnelle de chaque module, au-delà de ses seules déclarations Gradle.
4. Mettre en place et exécuter tests RLS avec deux utilisateurs Auth de test, sans exposer de secrets.
5. Corpus SMS anonymisé manquant : tests réels du parser restent bloqués; utiliser tests unitaires synthétiques uniquement si les prompts l'autorisent et les distinguer du corpus réel.

## Passation
- Fait : inspection statique des huit configurations Gradle; contradiction sur l'inclusion des modules corrigée dans README, STATUS et CONTINUITY.
- Non fait : build/tests, audit exhaustif PDF, audit fonctionnel complet des modules, tests RLS réels.
- Prochaine étape : revue des PDF et matrice prompt ↔ cahier ↔ code ↔ test ↔ statut, puis corrections vérifiées.
- Étape non terminée; ne pas déclarer Prompt 0–1 verts avant preuves.
