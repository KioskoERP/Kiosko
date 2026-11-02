# Fichier de passation — Socle commun — Prompt 0.5 — 2026-11-02

## 1. Fait

- Prompt 0.4 préparé : provisioning client et employés réservé au serveur, première connexion avec changement obligatoire du mot de passe, contrôle de session liée à un appareil, plafond de deux appareils distincts par point, verrouillage après cinq tentatives, récupération e-mail/manuelle sans SMS payant.
- Prompt 0.5 préparé : cache local SQLite/Room, outbox idempotente, synchronisation réseau par lots de 50 maximum, reprise WorkManager, conflits versionnés, immutabilité SMS et corrections append-only, contrôle d'horloge et périodes de grâce.
- Première livraison 0.4/0.5 : 28 tests Python locaux exécutés et réussis.
- Révérification consolidée avec les corrections 0.6 : 76/76 tests Python réussis (les dix contrôles 0.4/0.5 sont inclus dans la suite consolidée).
- Les ressources utilisateur sont traduites en français et anglais avec parité de clés.
- Les contrats SQL PostgreSQL 0.4 et 0.5 sont livrés mais non exécutés.

## 2. Fichiers créés ou modifiés

- `supabase/migrations/20261102100000_prompt_04_admin_provisioning.sql`
- `supabase/migrations/20261102110000_prompt_05_offline_sync.sql`
- `supabase/tests/20261102100000_prompt_04_admin_provisioning_contract.sql`
- `supabase/tests/20261102110000_prompt_05_offline_sync_contract.sql`
- `supabase/config.toml`
- `supabase/functions/admin-provision-account/index.ts`
- `supabase/functions/managed-login/index.ts`
- `supabase/functions/request-password-reset/index.ts`
- `supabase/functions/admin-reset-requests/index.ts`
- `supabase/functions/admin-process-reset/index.ts`
- `supabase/functions/complete-first-password-change/index.ts`
- `supabase/functions/complete-email-password-recovery/index.ts`
- `supabase/functions/sync-batch/index.ts`
- `local-schema/account_provisioning_model.py`
- `local-schema/offline_engine.py`
- `local-schema/sync_queue.sql`
- `local-schema/offline_records.sql`
- `core/shared/src/main/java/com/naxa/core/offline/*`
- `core/shared/src/main/java/com/naxa/core/security/*`
- `core/shared/src/main/res/values/strings.xml`
- `core/shared/src/main/res/values-en/strings.xml`
- `docs/EXECUTION_0.4_0.5.md`
- `docs/PASSATION_0.5.md`

## 3. Tables, fonctions et écrans

**Base 0.4 :** `account_security`, `private.login_attempt_locks`, `private.manual_password_reset_requests`; extensions de `devices` et `subscriptions`; fonctions d'administration, de connexion, de verrouillage, de récupération, d'inscription d'appareil et de révocation.

**Base 0.5 :** extensions de `sync_receipts`, table partitionnée `sync_documents` et sept partitions applicatives. `private.apply_sync_batch` applique des lots bornés; les reçus garantissent l'idempotence; `sync_payload_is_safe` filtre les champs sensibles.

**Android :** entités Room du cache et de la queue, DAO, dépôt d'écriture atomique, Worker et scheduler WorkManager, checkpoint d'horloge, politique de grâce, PIN/biométrie locale et commutateur local de compte.

**Écrans :** les API et ressources sont prêtes à être raccordées; les interfaces graphiques d'administration, de provisioning, de changement de mot de passe, de déverrouillage et de revue des conflits ne sont pas encore intégrées aux sept apps.

## 4. Décisions techniques

- La clé d'idempotence client est un UUID stable et unique.
- Lot réseau limité à 50 opérations; retries avec même clé.
- L'horodatage serveur est l'autorité pour départager les créations concurrentes.
- Les modifications avec version de base périmée sont renvoyées en conflit.
- Les sources SMS ne sont jamais modifiées; la correction est un document additionnel motivé et audité.
- Les données locales restent conservées après l'expiration du mode hors ligne.
- Essentiel/Pro : sept jours; Réseau : quatorze jours.
- Aucun PIN, OTP, mot de passe, token, SMS brut ou secret n'est stocké dans un payload métier.
- La clé `service_role` reste exclusivement dans les secrets serveur.
- Les migrations et Edge Functions sont préparées mais non déployées.

## 5. Tests et résultats

- Première exécution 0.4/0.5 : **28/28 réussis** (historique). La dernière suite consolidée est à **76/76 réussis**.
- La suite consolidée actuelle (76 tests) couvre les modèles de provisioning, cache/outbox/sync et notifications, idempotence, conflits, recul d'horloge, règles de correction, les sept tables de cache, concordance Room/DDL, ressources FR/EN, configuration locale et contrôles statiques des fonctions.
- Les tests PostgreSQL 0.2/0.3/0.4/0.5 n'ont pas été exécutés : aucune instance PostgreSQL locale, Docker ou CLI Supabase disponible.
- Edge Functions non exécutées sous Deno : seul un contrôle strict `tsc` est disponible; Deno absent.
- APK Android non construits : Gradle Wrapper, Gradle et Android SDK absents.

## 6. Prochaines étapes recommandées

1. Copier le patch sur `main` après revue et conserver les fichiers d'origine non concernés.
2. Monter un environnement Supabase local jetable PostgreSQL 17 et exécuter les migrations 0.2 → 0.3 → 0.4 → 0.5, puis tous les contrats et scénarios RLS.
3. Exécuter `deno check` et des tests HTTP Auth/Edge avec secrets jetables.
4. Restaurer le Gradle Wrapper et la version de catalogue du dépôt, compiler les sept APK et brancher `KioskoOfflineBootstrap.install` dans l'Application de chaque app.
5. Intégrer les écrans de provisioning, authentification, PIN/biométrie, changement de compte et revue des conflits.
6. Vérifier l'identifiant d'appareil inter-applications avec la même clé de signature sur au moins deux appareils réels.
7. Ne modifier le projet distant et les paramètres Auth hébergés qu'après autorisation écrite spécifique et recette locale réussie.

## 7. Migrations et autorisations

Migrations `20261102100000` et `20261102110000` préparées seulement. Elles doivent suivre strictement les migrations 0.2 et 0.3 lors d'une recette locale jetable. Aucun schéma distant, donnée distante, branche, Auth hébergé ou Edge Function distante n'a été modifié. Aucune CI, release ou publication n'a été déclenchée.

**Étape 0.5 préparée et démarrée. La validation d'intégration complète reste ouverte. Étape terminée. J'attends ton accord avant de passer à la suivante.**
