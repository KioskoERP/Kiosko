# Résultats des tests — Prompts 0.4 et 0.5

**Exécution :** 2 novembre 2026, environnement de préparation local.  
**Commande :** `python -m unittest discover -s local-schema/tests -v`.

## Résultat

**28/28 réussis**

| Groupe | Tests | Résultat |
|---|---:|---|
| Contrats statiques / fichiers | 10 | 10 réussis |
| Moteur offline de référence | 13 | 13 réussis |
| Modèle provisioning 0.4 | 5 | 5 réussis |
| **Total** | **28** | **28 réussis** |

## Couverture

- coupure réseau après commit serveur et relance sans doublon;
- répétition locale d'un événement;
- conflit à la création, conflit de version de base périmée et gagnant choisi côté serveur;
- correction append-only avec motif et rejet du payload sensible;
- immutabilité SMS basée aussi sur le type d'entité, même si le client omet son indicateur;
- limite des lots à 50, reprise par bail et conservation des données après expiration du mode hors ligne;
- recul d'horloge sur le même démarrage et après redémarrage;
- périodes de grâce 7/14 jours et états d'avertissement;
- création de comptes autorisée uniquement à un rôle autorisé, premier changement du mot de passe, lockout au cinquième échec et révocation du plus ancien appareil lors de l'ajout d'un troisième;
- exécution DDL SQLite, présence des sept caches applicatifs, correspondance colonnes SQLite/Room, parité ressources FR/EN et contrôles de contrats de code/fichiers.

## Ce que ces tests ne prouvent pas

Ces tests exécutent des modèles Python/SQLite et des assertions statiques. Ils ne compilent ni Kotlin/Android ni TypeScript/Deno et n'exécutent pas les migrations sur PostgreSQL. Ils ne prouvent donc pas l'exécution des politiques RLS, la validité des signatures SQL en conditions réelles, le comportement du serveur Auth hébergé, la révocation d'une session Supabase en production, ni une compilation APK.

Les deux fichiers de contrats PostgreSQL fournis doivent être exécutés après migrations sur une instance locale jetable. Les scénarios SQL 0.2 et 0.3 doivent également être exécutés dans cette base avant d'autoriser toute application distante.
