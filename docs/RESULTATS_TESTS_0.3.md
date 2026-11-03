# Résultats des contrôles — Prompt 0.3

Date : 2 novembre 2026.

## Matrice locale d'autorisation — 15/15

Commande exécutée : `python -m unittest -v /tmp/test_prompt_03_policy_matrix.py`.

Résultat : **15 tests réussis / 15**.

Scénarios couverts :
1. Compte mère voit tous les points de sa propre organisation et aucun autre tenant.
2. Gérant voit uniquement son point de vente attribué.
3. Gérant ne voit pas un propriétaire, même si ce dernier cumule d'autres rôles.
4. Administrateur plateforme n'accède pas aux lignes transactionnelles.
5. Commercial sans accès transactionnel, même avec rôle de gérant cumulé.
6. Partenaire sans accès transactionnel, même avec rôle de gérant cumulé.
7. Abonnement échu de deux jours avec sept jours de tolérance reste accessible.
8. Abonnement échu de dix jours avec trois jours de tolérance refuse lecture et écriture.
9. L'exception de récupération de paiement reste disponible après échéance.
10. Les abonnements annulés ou suspendus ne permettent pas d'ouvrir l'écran de paiement.
11. Seuls parent/administrateur d'organisation et gérant affecté peuvent ouvrir cet écran; opérateur et lecteur sont refusés.
12. Rôle viewer : lecture oui, écriture non.
13. Rôle operator : écriture uniquement dans le point attribué.
14. Les métadonnées de profil modifiables ne créent pas de rôle admin.
15. Plan inactif ou abonnement supprimé invalide l'accès.

## Contrôles statiques sur la migration courante — 19/19

Contrôles réalisés sur le contenu relu depuis `main` :
1. Délimiteurs SQL, chaînes, dollar quotes et parenthèses équilibrés.
2. Une seule transaction BEGIN/COMMIT.
3. 27 fonctions privées SECURITY DEFINER; chacune fixe `search_path = ''`.
4. Deux fonctions exposées public uniquement, les deux SECURITY INVOKER.
5. Aucune fonction SECURITY DEFINER directement exposée dans public.
6. Privilèges par défaut des futurs objets publics/privés fermés.
7. RLS activée sur les 33 tables gérées.
8. 35 policies créées après suppression des anciennes policies gérées.
9. Helpers d'identité basés sur Auth et annuaire provisionné, pas sur user_metadata.
10. Portée tenant/point de vente vérifiée par FK composite et helpers.
11. Administrateur, commercial et partenaire exclus des helpers transactionnels.
12. Tolérance d'abonnement configurable et appliquée.
13. Écran de paiement réservé au parent/administrateur d'organisation/gérant affecté.
14. Déclaration de paiement enregistrée comme claim et audit, sans créer de paiement.
15. RPC admin renvoie des agrégats uniquement.
16. Huit scénarios SQL présents avec ROLLBACK final.
17. Clés FR/EN identiques (56 par ressource).
18. Le statut d'envoi des notifications est modifiable uniquement par le serveur; le client ne peut renseigner que read_at/action_done_at.
19. Le fichier de contrat automatisé contient les assertions sur les RPC INVOKER, les privilèges par défaut, le rôle de récupération et la parité FR/EN.

## Intégration PostgreSQL

Le script `supabase/tests/2026110113_prompt_03_rls_scenarios.sql` contient huit scénarios SQL isolés, des assertions d'accès autorisé/refusé et un ROLLBACK final.

Le script est livré mais n'a pas été exécuté sur un moteur PostgreSQL local dans cette session. Aucun SQL n'a été exécuté sur le projet Supabase distant dans le cadre de cette livraison. Les résultats 15/15 portent sur la matrice de référence locale, pas sur l'intégration réelle du moteur PostgreSQL.
