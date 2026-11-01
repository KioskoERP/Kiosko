# Kiosko — État d'exécution unique

Réinitialisation de méthode : 2026-11-01  
Source normative : prompts et cahiers des charges versionnés dans le dépôt; pour le prompt commun, `Prompt/Prompts_00_Socle_commun.pdf`.  
Principe : ce fichier est le journal courant unique; les rapports anciens ne remplacent pas les preuves du présent journal.

## Objectif urgent
Livrer une version conforme et vérifiable des sept applications Android et du backend partagé, en priorisant les exigences bloquantes de livraison.

## Contraintes actives
- Dépôt `KioskoERP/Kiosko`, branche `main` uniquement.
- Pas de branche, PR, CI, déploiement ni dépense non autorisés.
- Pas de mutation Supabase sans accord explicite.
- Aucune exigence, preuve ou réussite de test ne peut être supposée.
- Respecter le périmètre explicite de chaque prompt; le prompt 0.1 interdit le code et exige un accord écrit avant le prompt 0.2.

## État de référence
- Structure Gradle actuelle : `:app`, `:core:shared` et six modules `:apps:*`.
- Configuration existante : AGP 8.10.1, Kotlin 2.1.20, compile/target SDK 35, min SDK 26; inspection statique seulement.
- Matrice cible proposée par le cadrage 0.1 : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26. Pas encore appliquée.
- Build et tests Android : non exécutés.
- État Supabase antérieurement observé : migrations 0001–0007 et RLS sur 10 tables; aucune mutation distante dans les tâches 0.1.

## Journal de travail — source unique
| ID | Action | État | Preuve / résultat |
|---|---|---|---|
| RESET-001 | Définir les prompts/cahiers comme source normative et invalider les anciens statuts non revalidés | Fait | Journal courant |
| RESET-002 | Inventaire des sources normatives 00–07 et cahiers 01–07 | En cours | Prompt 00 identifié; les autres documents sont dans l'archive et le dépôt |
| RESET-003 | Matrice initiale exigences → zones de code → tests → statut | Fait (inventaire) | `docs/MATRICE_TRAÇABILITE_INITIALE.md` |
| 0.1 | Cadrage technique, comparaison des piles et décisions d'architecture | Terminé (documentaire) | `docs/DECISIONS_TECHNIQUES_0.1.md`; rapport `docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md` |
| 0.2 | Schéma PostgreSQL commun, migrations à préparer non appliquées | En attente d'accord écrit | Ne pas commencer avant validation du porteur |
| RESET-004 | Corrections de code, contrôles locaux et tests par lot | À poursuivre après les prompts de cadrage autorisés | — |

## Règle d'exécution et anti-contradiction
Un écart détecté devient une tâche de correction immédiate dans le périmètre autorisé. Il ne sert pas de prétexte pour arrêter l'exécution. Chaque résultat porte un état et une preuve; après correction, relire le fichier ou le test et mettre à jour cette ligne. Quand un prompt interdit le code ou exige une approbation préalable, respecter cette limite et livrer entièrement les artefacts documentaires demandés.

README et CONTINUITY résument ce tableau; ils ne créent pas d'états concurrents.

## Prochaine action
Obtenir la validation écrite du cadrage 0.1 puis exécuter le prompt 0.2, en préparant les migrations localement sans les appliquer.
