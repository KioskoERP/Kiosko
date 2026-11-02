# Résultats consolidés — Prompts 0.4, 0.5 et 0.6

**Date :** 2 novembre 2026  
**Périmètre :** tests locaux du patch `Kiosko_0.4_0.6_patch`.  
**Verdict local :** PASS — 76/76 tests Python, 16 fichiers TypeScript soumis au contrôle strict, 10 assertions Kotlin JVM et 135 clés FR/EN identiques.

## 1. Suite Python

Commande exécutée à la racine du patch :

```bash
PYTHONDONTWRITEBYTECODE=1 python -m unittest discover -s local-schema/tests -v
```

Résultat observé :

```text
Ran 76 tests in 0.142s
OK
```

| Fichier | Tests | Résultat |
|---|---:|---|
| `test_contract_artifacts.py` | 10 | PASS |
| `test_offline_engine.py` | 13 | PASS |
| `test_prompt_04_model.py` | 5 | PASS |
| `test_prompt_06_contract.py` | 29 | PASS |
| `test_prompt_06_notifications.py` | 19 | PASS |
| **Total** | **76** | **PASS** |

Les contrôles fonctionnels couvrent notamment :
- provisioning administrateur, changement initial de mot de passe, cinq échecs et révocation du plus ancien appareil au troisième appareil distinct ;
- outbox, lots de 50, reprise après perte réseau, idempotence, conflit de version, immutabilité des sources SMS, corrections motivées et grâce hors ligne 7/14 jours ;
- événement identique deux fois = une seule alerte, notifications locales hors connexion, priorités critiques, préférences, plages horaires traversant minuit, réarmement après restauration, états reçu/lu/action faite, jeton FCM et validation WhatsApp ;
- préférences locales non synchronisées protégées contre les données serveur périmées et synchronisation conditionnelle par version ;
- reçus monotones via RPC atomique, bail de dispatcher par appareil et révocation FCM préalable à la déconnexion.

## 2. Contrôle TypeScript des Edge Functions

Les 16 fichiers `.ts` sous `supabase/functions/` ont passé un contrôle strict `tsc --noEmit` avec une déclaration de surface minimale pour `Deno` et l'import Supabase distant.

Résultat : **PASS statique**. Ce contrôle n'est pas une exécution Deno, ne teste pas les appels réseau Supabase/Google et ne remplace pas `deno check` ni les tests HTTP d'intégration.

## 3. Contrôle Kotlin JVM

`NotificationPolicy.kt` a été compilé et exécuté avec `kotlinc` sur la JVM, avec un stub de l'entité Room `AlertThresholdStateEntity` pour isoler le moteur pur.

Résultat : **PASS — 10 assertions**, couvrant priorité critique, préférence désactivée, heures calmes, traversée de minuit, configuration temporelle invalide et réarmement d'un seuil.

Ce contrôle ne compile pas les composants Android/Compose/Room ni les manifestes fusionnés.

## 4. Ressources et schéma local

- Tous les XML Android analysés sont valides.
- Les ressources ont une parité exacte de **135 clés françaises et anglaises**.
- Le test SQLite complet exécute `sync_queue.sql` puis `offline_records.sql` dans l'ordre prévu, et vérifie les tables des sept applications et les colonnes de l'outbox.
- La migration Room 1→2 et les entités de notifications sont contrôlées statiquement; Room/KAPT n'a pas été exécuté faute de Gradle et du wrapper du dépôt.

## 5. Contrôles non exécutés — ne pas marquer verts

| Contrôle | Raison | État |
|---|---|---|
| Migrations et contrats PostgreSQL 0.2→0.6 | `psql`, Docker et base PostgreSQL locale jetable absents | À exécuter |
| Scénarios d'intégration RLS/Auth 0.3/0.4 | Nécessitent PostgreSQL et fixtures Auth | À exécuter |
| Runtime des 16 Edge Functions | Deno absent; seul `tsc` strict a été lancé | À exécuter |
| Compilation des sept APK | Pas de Gradle, de Gradle Wrapper présent dans le repo, ni d'Android SDK dans l'environnement | À exécuter |
| Tests réels FCM | Aucun `google-services.json`, projet Firebase ou secret de compte de service fourni | À configurer/tester |
| Déclenchement périodique `notification-dispatch` | L'ordonnanceur sécurisé n'est pas configuré | À configurer/tester |
| Intégration Auth/navigation dans les sept apps | Les `MainActivity` du dépôt restent des placeholders; le runtime et les écrans partagés ne sont pas encore raccordés aux sessions hôtes | À intégrer |

**Conclusion :** les critères de livrables et contrôles locaux du Prompt 0.6 sont au vert. Le lot n'est pas certifié comme vert d'intégration ou de production. Aucune de ces lignes ouvertes n'est présentée comme un test réussi.
