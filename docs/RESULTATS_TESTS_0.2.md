# Résultats des tests locaux — Prompt 0.2

**Date :** 1 novembre 2026  
**Résultat : 15 tests réussis / 15.**

## Environnement
- Python 3.13.5
- SQLite 3.46.1
- Exécution : `python -m unittest discover -s local-schema/tests -v`
- Base de test SQLite en mémoire; aucune donnée de production utilisée.

## Contrôles de structure — 7/7
1. Présence et ordre des trois migrations Prompt 0.2.
2. Équilibre des parenthèses, chaînes, blocs dollar-quote et transactions BEGIN/COMMIT.
3. Présence des 21 nouvelles tables dans la séquence.
4. Chaque migration est identifiée comme préparée uniquement.
5. Égalité des clés de ressources XML français/anglais.
6. Révocation explicite des privilèges de table anon/authenticated dans les trois migrations.\n7. Présence de chaque entité du prompt dans le dictionnaire de données.

## Contrôles SQLite sync_queue — 8/8
1. Valeurs par défaut pending et attempts=0.
2. Unicité de operation_id comme clé d'idempotence.
3. Refus d'un code application inconnu.
4. Refus d'un type d'opération inconnu.
5. Refus d'un état inconnu.
6. Refus d'un nombre de tentatives négatif.
7. Cycle retry puis succeeded, avec identifiant serveur et date de fin.
8. Présence des trois index de reprise, d'entité et d'organisation/application.

## Contrat PostgreSQL
Le script `supabase/tests/2026110113_prompt_02_schema_contract.sql` est fourni. Il contrôle les tables/colonnes, la FK composite de portée, l'unicité du rapprochement, l'audit append-only, l'activation RLS et la révocation des droits SELECT pour anon/authenticated. Il est destiné à une base Supabase/PostgreSQL locale jetable après application des trois migrations préparées. Aucune migration n'a été appliquée au projet Supabase distant.
