# Kiosko — État d'exécution unique

Réinitialisation de méthode : 2026-11-01
Source normative : prompts et cahiers des charges versionnés dans le dépôt.
Principe : ce fichier remplace les anciens états de travail comme tableau courant. Les anciennes notes sont historiques, non des preuves d'état actuel sans revalidation.

## Objectif urgent
Livrer une version conforme et vérifiable des sept applications Android et du backend partagé, en priorisant les exigences bloquantes de livraison.

## Contraintes actives
- Dépôt `KioskoERP/Kiosko`, branche `main` uniquement.
- Pas de branche, PR, CI, déploiement ni dépense non autorisés.
- Pas de mutation Supabase sans accord explicite.
- Aucune exigence, preuve ou réussite de test ne peut être supposée.

## État de référence
- Dépôt et projet Supabase identifiés.
- Structure Gradle déclarée : `:app`, `:core:shared`, six modules `:apps:*`.
- Inspection statique antérieure des huit fichiers Gradle : faite; compilation et tests : non exécutés/non prouvés.
- Migrations Supabase 0001–0007 et RLS sur 10 tables rapportées comme appliquées/activées; à revalider seulement si une tâche backend en dépend.
- Conformité détaillée des exigences : **à reconstruire depuis les documents normatifs**, pas depuis les anciens rapports.

## Journal de travail — source unique
| ID | Action | État | Preuve / résultat |
|---|---|---|---|
| RESET-001 | Définir les prompts/cahiers comme source normative et invalider les anciens statuts non revalidés | Fait | Ce document |
| RESET-002 | Inventaire exhaustif des prompts, cahiers, modules et critères de livraison | En cours | À consigner ici |
| RESET-003 | Matrice exigences → fichiers → tests → verdict | À faire | — |
| RESET-004 | Corrections prioritaires, vérification et relecture diff | À faire | — |

## Règle anti-contradiction
Chaque résultat doit porter un état (Vérifié / Échoué / Non exécuté / Bloqué), une preuve datée et le périmètre exact. Lorsqu'un résultat change, mettre à jour cette ligne au lieu de dupliquer une ancienne conclusion. README et CONTINUITY résument ce tableau; ils ne créent pas d'états concurrents.

## Prochaine action
Lire les sources normatives depuis le dépôt, établir la liste d'exigences et les priorités de livraison, puis exécuter les corrections par lots vérifiables.
