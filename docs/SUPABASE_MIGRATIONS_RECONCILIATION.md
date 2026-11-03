# Reconciliation de l'historique Supabase

## Historique de migrations

Le dépôt suit maintenant les dix versions déjà présentes dans
`supabase_migrations.schema_migrations` du projet Supabase, avec les mêmes
horodatages et suffixes : les sept versions historiques 0001–0007 et les trois
migrations Prompt 0.2 (`20261101130000` à `20261101130200`). La prochaine
migration non enregistrée dans cet historique est Prompt 0.3
(`20261101130300`).

- `20261101115716` à `20261101115734` : migrations de socle 0001–0003,
  reprises depuis les trois anciens fichiers non horodatés du dépôt.
- `20261101115833` à `20261101115953` : points de contrôle historiques 0004–0006.
  Leurs scripts historiques complets n'étaient pas présents dans le dépôt.
  Pour une reconstruction propre, ils sont représentés par des marqueurs sans
  changement de schéma : la migration horodatée Prompt 0.3 remplace ensuite
  l'ensemble des policies RLS gérées et redéfinit les helpers nécessaires.
- `20261101120002` : index FK historiques 0007, reconstruits à partir du
  catalogue du projet (cinq index non uniques).
- Après les dix versions déjà enregistrées, les migrations Prompt 0.3 à 0.11
  sont en attente et restent ordonnées par horodatage.

Les marqueurs 0004–0006 ne reproduisent pas les anciennes policies intermédiaires.
Ils ne doivent donc pas être traités comme une version de schéma autonome à
déployer avant Prompt 0.3. Sur une reconstruction propre, le jeu de policies
intermédiaires est volontairement omis ; Prompt 0.3 installe directement le
jeu final avant toute exécution applicative. Cette stratégie n'a pas encore été
validée par un reset PostgreSQL 17.

## Corrections de compatibilité PostgreSQL

- Prompt 0.3 conserve les noms d'arguments des fonctions privées
  `private.has_org_role(org_id, allowed_roles)` et
  `private.is_org_member(org_id)`. PostgreSQL ne permet pas de renommer les
  arguments d'une fonction avec `CREATE OR REPLACE FUNCTION`.
- Les privilèges par défaut concernent explicitement les objets créés par le
  rôle `postgres`, dans `public` et `private`. Les rôles API ne reçoivent
  aucun droit par défaut sur les futurs objets ; les migrations de fonctionnalité
  accordent ensuite les droits précis nécessaires.
- Le wrapper public `admin_gift_subscription_months` est `SECURITY INVOKER`.
  La logique privilégiée demeure dans la fonction privée correspondante.

## Contrats SQL

Le scénario RLS Prompt 0.3 utilise des blocs dollar-quotés équilibrés et termine
par `ROLLBACK`, afin que les fixtures jetables ne restent pas dans la base.
Les contrats SQL 0.2, 0.4–0.8 et 0.10–0.11 sont conservés et contrôlent les
tables, colonnes, privilèges, fonctions et policies attendus.

## Portée d'exécution

Cette correction de sources et de tests ne modifie pas le projet Supabase
principal. L'exécution PostgreSQL 17 reste à effectuer sur une branche temporaire
après confirmation du coût horaire annoncé séparément. Aucun déploiement,
merge de branche Supabase ou changement de production n'est inclus.
