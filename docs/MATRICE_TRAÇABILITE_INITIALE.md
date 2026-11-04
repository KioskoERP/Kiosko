# Kiosko — Matrice de traçabilité des prompts

Mise à jour : 4 novembre 2026  
Les statuts de lot distinguent les artefacts livrés, les contrôles locaux exécutés et les tests d'intégration PostgreSQL préparés.

## Socle commun — Prompt 00
| ID | Exigence / livrable | Chemin principal | État |
|---|---|---|---|
| 0.1 | Pile, monorepo, conventions, IDs, bibliothèques/licences, versions, distribution, décisions et passation | docs/DECISIONS_TECHNIQUES_0.1.md; docs/PASSATION_0.1.md | **TERMINÉ** |
| 0.2 | Schéma partagé, migrations additives, entités compte/abonnement/transverse, sync_queue SQLite, dictionnaire, FR/EN, tests et passation | supabase/migrations/2026110113*; local-schema/sync_queue.sql; docs/data-dictionary.md; docs/PASSATION_0.2.md | **TERMINÉ — migrations préparées non appliquées** |
| 0.3 | Helpers d'autorisation, droits SQL minimaux, RLS tenant/outlet/roles/abonnement, exception paiement, tests et passation | supabase/migrations/20261101130300_prompt_03_security_rls.sql; supabase/tests/2026110113_prompt_03_rls_scenarios.sql; docs/PASSATION_0.3.md | **TERMINÉ — migration préparée non appliquée; 15 tests de matrice et 19 contrôles statiques au vert** |
| 0.4 | Provisionnement administrateur, liaison Auth/profiles/users, aucun signup libre | auth/admin, backend, app | À exécuter |
| 0.5 | Room, offline-first, queue, conflits, reprise sync | core/shared | À exécuter |
| 0.6 | Notifications et préférences | core/shared, backend | À exécuter |
| 0.7 | WhatsApp sans PIN/OTP, briefings matin/soir | core/shared | À exécuter |
| 0.8 | Abonnement par app, paiement, tolérance et blocage | backend, UI | Helpers et règles de tolérance préparés en 0.3; intégration métier à exécuter |
| 0.9 | Thème par logo, FR/EN, accessibilité | core/shared, apps | À exécuter |
| 0.10 | Admin web responsive/installable | admin web | À exécuter |
| 0.11 | Signature APK, protection, exports marqués | Android/build | À exécuter |
| 0.12 | IA locale, validation humaine, données sensibles | core/shared | À exécuter |
| 0.13 | Distribution privée APK, mise à jour et procédure de remise | docs/build | À exécuter |

## Kiosko — Prompt 01
| ID | Exigence | Zone cible | État |
|---|---|---|---|
| 1.1 | Lecture SMS et parseur versionné, exclusion PIN/OTP | SMS/parser | À exécuter |
| 1.2 | Soldes cohérents, idempotence/doublons, À classer | transactions | **Partiel** — garde-fou serveur ID transaction doublonné ajouté ; moteur de ledger et UI non livrés, tests à exécuter |
| 1.3 | Natures, floats, espèces et exactitude CFA | ledger | À exécuter |
| 1.4 | Saisie/import de secours sans perte | transactions | À exécuter |
| 1.5 | Changement téléphone, réassociation/import | appareils/sync | À exécuter |
| 1.6 | Dashboard gérant, caisse et float | UI Kiosko | À exécuter |
| 1.7 | Transactions, commissions, crédits, exports | Kiosko | À exécuter |
| 1.8 | Protocole compatibilité 4–5 appareils | tests/docs | À exécuter |
| 1.9 | Mode admin activation abonnements | admin/backend | À exécuter |
| 1.10 | Compte mère, transferts, Wave, services paramétrables | Kiosko | À exécuter |
| 1.11 | Commercial, partenaire, parrainage, promotion | backend/UI | À exécuter |
| 1.12 | IA, assistant, sauvegarde Drive | Kiosko | À exécuter |
| 1.13 | BI admin, recette et finition | tests/docs | À exécuter |

## Applications spécialisées
| Prompt | Périmètre | État |
|---|---|---|
| 02 Bootik | Catalogue, caisse, stock, clients, fournisseurs, équipe, compta, multi-boutiques, IA, recette | À exécuter |
| 03 Zipple | Salle, carte, recettes, caisse, boissons, équipe, fidélité, IA, recette | À exécuter |
| 04 NAXA Services | Prestations, caisse, agenda, pressing, commissions, fidélité, consommables, compta, IA | À exécuter |
| 05 CotiZ | Groupes, membres, cotisations, tours, séances, paiements, épargne, solidarité, prêts contrôlés, IA | À exécuter |
| 06 Loyable | Biens, locataires, contrats, échéances, paiements, quittances, travaux, cautions, multi-propriétaires | À exécuter |
| 07 NAXA Hotel | Chambres, réservations, check-in/out, folios, ménage, maintenance, stock/restauration, iCal, compta | À exécuter |
