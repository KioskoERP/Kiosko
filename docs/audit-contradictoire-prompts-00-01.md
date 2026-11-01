# Audit contradictoire — Prompts 0–1

Date : 2026-11-01  
Branche : `main`  
Verdict : **NON VERT**. Ce document sépare les faits vérifiés des affirmations qui ne disposent pas encore de preuve suffisante.

## Méthode
Pour chaque exigence, rechercher une preuve positive, puis tenter de la réfuter par l'état du dépôt, une configuration contradictoire ou l'absence de test. Une absence de preuve n'est pas convertie en réussite.

## Constats et dispositions

| Sujet | Preuve observée | Contradiction / réfutation | Disposition |
|---|---|---|---|
| Décision Prompt 0.1 | Validation explicite du porteur, consignée dans STATUS/CONTINUITY | Cette validation ne démontre pas à elle seule l'exécution des livrables techniques | Conserver « décision validée », sans extrapoler « prompt complet » |
| Backend Supabase | Migrations 0001–0007 appliquées; RLS sur 10 tables; Security Advisor rapporté vert après 0006 | Aucun test de bout en bout avec deux JWT Auth distincts; état vide antérieur | Backend/migrations documentés comme appliqués; isolation tenant reste non prouvée |
| Architecture Android | Décision cible : socle partagé + sept apps | `settings.gradle.kts` n'inclut que `:app`; aucune structure de sept applications/shared modules | Écart confirmé; ne pas ajouter des modules au hasard avant d'extraire les critères exacts et conventions du prompt |
| Android build | Gradle config et starter Compose présents | Aucun build local exécuté et aucun résultat vérifiable fourni | Non testé; pas de vert |
| Prompt 0 / Prompt 1 / cahier Kiosko | PDFs versionnés dans `Prompt/` et `Cahiers de charge/` | Leur contenu n'a pas encore été extrait et confronté ligne à ligne au code et aux tests dans cette passe | Audit de conformité bloquant; ne pas inventer les critères |
| SMS / OTP | Règle de confidentialité documentée : ne pas lire/stocker/transmettre/afficher OTP/PIN | Corpus SMS réel anonymisé absent; aucune preuve de tests sur corpus | Tests réels bloqués; tests synthétiques ne peuvent prouver la couverture du corpus |

## Contrôles techniques complémentaires requis
- Extraire le texte exact de `Prompt/Prompts_00_Socle_commun.pdf`, `Prompt/Prompts_01_Kiosko.pdf` et `Cahiers de charge/Cahier_des_charges_01_Kiosko.pdf`.
- Produire une matrice exigence → implémentation → test → preuve → verdict.
- Corriger les modules Gradle conformément aux exigences extraites, puis exécuter les tâches Gradle localement (sans CI).
- Exécuter les tests RLS avec deux comptes Auth de test distincts et leurs JWT, en démontrant accès autorisé et refus inter-tenant sans exposer de secrets.
- Fournir un corpus SMS anonymisé réel ou maintenir cette ligne bloquée.

## Limites d'autorisation
Travail sur `main` uniquement. Aucun CI, déploiement ou dépense. Aucune preuve ni approbation ne doit être simulée.
