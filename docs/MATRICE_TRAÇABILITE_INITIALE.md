# Kiosko — Matrice initiale de traçabilité

Date : 2026-11-01  
Sources : prompts texte 00–07 et cahiers des charges 01–07.  
Le statut de 0.1 reflète la livraison du document de décisions, et non une validation de toutes les fonctionnalités futures.

## Socle commun — Prompt 00
| ID | Exigence / livrable | Zone cible | État |
|---|---|---|---|
| 0.1 | Pile, structure, monorepo, conventions, IDs, bibliothèques/licences, versions, document de décisions et passation | `docs/DECISIONS_TECHNIQUES_0.1.md`, `docs/PASSATION_0.1.md` | **TERMINÉ** |
| 0.2 | Schéma commun, migrations ordonnées, dictionnaire, sync_queue locale | supabase/migrations, core/shared | À exécuter après accord |
| 0.3 | RLS tenant/outlet/admin/roles/abonnement + tests SQL | migrations, tests SQL | À exécuter |
| 0.4 | Provisionnement admin, aucun signup libre | auth/admin, app | À exécuter |
| 0.5 | Offline-first, queue, conflits, reprise sync | core/shared | À exécuter |
| 0.6 | Notifications et préférences | core/shared, backend | À exécuter |
| 0.7 | WhatsApp sans PIN/OTP, briefings matin/soir | core/shared | À exécuter |
| 0.8 | Abonnement par app, paiement, tolérance et blocage | backend, UI | À exécuter |
| 0.9 | Thème par logo, FR/EN, accessibilité | core/shared, apps | Conventions définies; implémentation à exécuter |
| 0.10 | Admin web responsive/installable | admin web | À exécuter |
| 0.11 | Signature APK, protection, exports marqués | Android/build | Principes définis; implémentation à exécuter |
| 0.12 | IA locale, validation humaine, données sensibles | core/shared | À exécuter |
| 0.13 | Distribution APK privée et mise à jour préparées | docs/build | Canal privé décidé; procédure à exécuter |

## Kiosko — Prompt 01
| ID | Exigence / livrable | Zone cible | État |
|---|---|---|---|
| 1.1 | Lecture SMS et parseur versionné, exclusion PIN/OTP | SMS/parser | À exécuter |
| 1.2 | Soldes cohérents, idempotence/doublons, À classer | transactions | À exécuter |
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
| 02 Bootik | Catalogue/variantes, caisse, rapprochement SMS, stock/gaz, clients/ardoise/fidélité, fournisseurs, équipe/antifraude, compta/TVA, multi-boutiques, IA, recette | À exécuter |
| 03 Zipple | Salle/tables/carte, recettes/coûts, caisse/ardoise, boissons/consignes/pertes, braiseur, équipe/fidélité, IA, recette | À exécuter |
| 04 NAXA Services | Prestations/caisse, agenda, pressing, prestataires/commissions, clients/fidélité, consommables/compta/multi-salons, IA/recette | À exécuter |
| 05 CotiZ | Groupes/membres/cotisations, tours/pénalités, séances/PV, paiements/rappels, épargne/solidarité, prêts derrière feature flag, IA/recette | À exécuter |
| 06 Loyable | Biens/locataires/contrats, échéances/paiements, quittances/relances, charges/travaux/cautions/états des lieux, multi-propriétaires, IA/recette | À exécuter |
| 07 NAXA Hotel | Chambres/tarifs/taxes, réservation sans double vente, check-in/out/registre, folio/facturation, ménage/maintenance, personnel/clôture nuit, stock/restauration, clients/avis/iCal, compta, multi-hôtels, IA/recette | À exécuter |

## Règles transversales du projet
- Textes FR/EN externalisés.
- Calculs CFA exacts au franc.
- Offline-first et synchronisation idempotente.
- PIN/OTP non lus, non conservés, non transmis et non affichés.
- Aucun numéro ou SMS brut transmis à un service externe.
- Aucun paiement/solde validé ou modifié par l'IA seule.
- Accès clients provisionnés par l'administration et RLS stricte.
- UX adaptée aux téléphones modestes; grands boutons, parcours simples, contraste au moins 4,5:1.

## Prochaine étape
Prompt 0.2 — schéma de données commun.
