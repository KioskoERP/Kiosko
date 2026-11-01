# Kiosko — Matrice initiale de traçabilité

Date : 2026-11-01  
Sources : prompts texte 00–07 (version 1.0, 31 octobre 2026) et cahiers des charges 01–07.  
Règle : cette matrice est un inventaire de périmètre, pas une déclaration de conformité. Les verdicts fonctionnels seront renseignés après inspection du code et tests.

## Socle commun — Prompt 00
| ID | Exigence / livrable | Zone cible | État |
|---|---|---|---|
| 0.1 | Choix de pile, monorepo, conventions, IDs, bibliothèques/licences, document de décisions | `docs/DECISIONS_TECHNIQUES_0.1.md` | **Terminé — documentaire**; implémentation/configuration explicitement hors du prompt 0.1 |
| 0.2 | Schéma commun, migrations ordonnées, dictionnaire, sync_queue locale | supabase/migrations, core/shared | En attente d'accord écrit |
| 0.3 | RLS tenant/outlet/admin/roles/abonnement + tests SQL | migrations, tests SQL | À exécuter |
| 0.4 | Provisionnement admin, aucun signup libre | auth/admin, app | À exécuter |
| 0.5 | Offline-first, queue, conflits, reprise sync | core/shared | À exécuter |
| 0.6 | Notifications et préférences | core/shared, backend | À exécuter |
| 0.7 | WhatsApp sans PIN/OTP, briefings matin/soir | core/shared | À exécuter |
| 0.8 | Abonnement par app, paiement, tolérance et blocage | backend, UI | À exécuter |
| 0.9 | Thème par logo, FR/EN, accessibilité | core/shared, apps | Conventions définies en 0.1; implémentation à exécuter |
| 0.10 | Admin web responsive/installable | admin web | À exécuter |
| 0.11 | Signature APK, protection, exports marqués | Android/build | À exécuter |
| 0.12 | IA locale, validation humaine, données sensibles | core/shared | À exécuter |
| 0.13 | Distribution APK et mise à jour préparées, non publiées | docs/web | À exécuter |

## Kiosko — Prompt 01
| ID | Exigence / livrable | Zone cible | État |
|---|---|---|---|
| 1.1 | Lecture SMS et parseur versionné, exclusion PIN/OTP | SMS/parser | À vérifier |
| 1.2 | Soldes cohérents, idempotence/doublons, À classer | transactions | À vérifier |
| 1.3 | Natures, floats, espèces et exactitude CFA | ledger | À vérifier |
| 1.4 | Saisie/import de secours sans perte | transactions | À vérifier |
| 1.5 | Changement téléphone, réassociation/import | appareils/sync | À vérifier |
| 1.6 | Dashboard gérant, caisse et float | UI Kiosko | À vérifier |
| 1.7 | Transactions, commissions, crédits, exports | Kiosko | À vérifier |
| 1.8 | Protocole compatibilité 4–5 appareils | tests/docs | À vérifier |
| 1.9 | Mode admin activation abonnements | admin/backend | À vérifier |
| 1.10 | Compte mère, transferts, Wave, services paramétrables | Kiosko | À vérifier |
| 1.11 | Commercial, partenaire, parrainage, promotion | backend/UI | À vérifier |
| 1.12 | IA, assistant, sauvegarde Drive | Kiosko | À vérifier |
| 1.13 | BI admin, recette et finition | tests/docs | À vérifier |

## Applications spécialisées
| Prompt | Périmètre | État |
|---|---|---|
| 02 Bootik | Catalogue/variantes, caisse, rapprochement SMS, stock/gaz, clients/ardoise/fidélité, fournisseurs, équipe/antifraude, compta/TVA, multi-boutiques, IA, recette | À vérifier |
| 03 Zipple | Salle/tables/carte, recettes/coûts, caisse/ardoise, boissons/consignes/pertes, braiseur, équipe/fidélité, IA, recette | À vérifier |
| 04 NAXA Services | Prestations/caisse, agenda, pressing, prestataires/commissions, clients/fidélité, consommables/compta/multi-salons, IA/recette | À vérifier |
| 05 CotiZ | Groupes/membres/cotisations, tours/pénalités, séances/PV, paiements/rappels, épargne/solidarité, prêts derrière feature flag, IA/recette | À vérifier |
| 06 Loyable | Biens/locataires/contrats, échéances/paiements, quittances/relances, charges/travaux/cautions/états des lieux, multi-propriétaires, IA/recette | À vérifier |
| 07 NAXA Hotel | Chambres/tarifs/taxes, réservation sans double vente, check-in/out/registre, folio/facturation, ménage/maintenance, personnel/clôture nuit, stock/restauration, clients/avis/iCal, compta, multi-hôtels, IA/recette | À vérifier |

## Contrôles transversaux obligatoires
- [ ] Textes FR/EN externalisés, aucune chaîne utilisateur en dur.
- [ ] Montants en CFA, calculs exacts au franc.
- [ ] Offline-first et synchronisation idempotente.
- [ ] Aucun PIN/OTP lu, stocké, transmis, affiché ou inclus dans WhatsApp.
- [ ] Aucun numéro/SMS brut transmis à un service externe.
- [ ] Aucun paiement/solde validé ou modifié par l'IA seule.
- [ ] Accès provisionnés par administration, RLS stricte et isolation multi-tenant.
- [ ] UX téléphones d'entrée de gamme, gros boutons, parcours ≤3 actions, contraste ≥4,5:1.
- [ ] Tests locaux documentés; aucune CI/déploiement/migration distante sans autorisation.

## Prochaine tranche
Prompt 0.2 — concevoir le schéma commun et les migrations SQL **sans les appliquer**, après accord écrit sur la fin du prompt 0.1.
