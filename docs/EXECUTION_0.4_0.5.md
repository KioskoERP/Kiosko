# Kiosko — Exécution des prompts 0.4 et 0.5

**Date :** 2 novembre 2026  
**Cible de travail :** `KioskoERP/Kiosko`, branche `main`  
**Livraison :** patch préparé localement, non poussé et non déployé.

## 1. Résumé exécutif

Le lot contient les artefacts techniques des prompts 0.4 (comptes créés par l'administration) et 0.5 (offline-first, Room, outbox idempotente, synchronisation par lots, conflits, corrections et période de grâce). Il corrige les dépendances documentaires et de conception nécessaires pour commencer 0.5 sans casser les règles 0.4.

**Résultat des contrôles exécutables ici : 28/28 tests Python passent** après ajout des contrats statiques et des gardes de cohérence locale. Cela couvre le modèle SQLite de provisionnement, le moteur de synchronisation de référence, la structure SQLite, les ressources FR/EN et certains contrats de fichiers.

Ce score n'est pas un résultat d'intégration PostgreSQL, Supabase Auth, Deno ou Gradle. Aucun serveur PostgreSQL/Supabase local, Docker, Deno, Gradle ou Android SDK n'est disponible dans cet environnement. Les tests SQL PostgreSQL, les Edge Functions et les APK ne sont donc pas présentés comme exécutés.

## 2. Prompt 0.4 — Comptes créés par l'administration

### Livrables préparés

- Migrations `20261102100000_prompt_04_admin_provisioning.sql`.
- Edge Functions : `admin-provision-account`, `managed-login`, `request-password-reset`, `admin-reset-requests`, `admin-process-reset`, `complete-first-password-change`, `complete-email-password-recovery`.
- `supabase/config.toml` local avec inscription libre et connexions anonymes désactivées.
- Modèle de référence SQLite et tests d'autorisation, de changement initial de mot de passe, de verrouillage au cinquième échec, de rôles et de troisième appareil.
- Code de coffre PIN local via Android Keystore, helper biométrique et commutateur local de comptes.

### Décisions de sécurité

- Création Auth et finalisation métier réservées à des Edge Functions côté serveur; la clé `service_role` n'est jamais dans les APK.
- Le client ne choisit jamais son rôle; les autorisations sont validées à partir de `auth.uid()` et des tables `user_roles`/`roles` côté serveur.
- Le changement initial de mot de passe est obligatoire avant l'accès aux données métier.
- L'accès métier est lié à la session Auth active et à une ligne d'appareil non révoquée.
- Le plafond est de deux identifiants d'appareils physiques actifs par point, indépendamment des applications. Un nouvel appareil révoque les lignes de l'appareil le plus ancien et déclenche une notification au propriétaire.
- Le PIN à quatre chiffres est local; aucun PIN n'est stocké côté serveur.
- Cinq échecs de mot de passe entraînent un verrouillage temporaire de quinze minutes.
- La récupération utilise l'e-mail si disponible. Sinon, une demande de traitement manuel attend une vérification d'identité effectuée par l'administration. Aucun SMS payant n'est envoyé.
- Le lien de téléchargement est marqué `pending_apk_release` tant qu'un APK privé signé n'existe pas; aucun lien fictif n'est généré.

### Limites restantes avant mise en production

- L'attestation `identity_verified` de l'Edge Function manuelle représente la validation humaine de l'administrateur; un workflow administratif visuel et son journal opérationnel restent à intégrer.
- Le parcours utilisateur d'inscription, changement de mot de passe, déverrouillage PIN/biométrie et écran d'administration ne sont pas branchés aux `MainActivity` des sept applications.
- Le commutateur local sélectionne un utilisateur après validation de son PIN; le gestionnaire de sessions Auth doit fournir le jeton propre à cet utilisateur. La couche de stockage/rotation des sessions de chaque employé et les écrans restent à intégrer.
- La limite inter-applications suppose que les sept APK partagent la même clé de signature Android (ou une lineage compatible). L'ID Android est hashé localement; la stabilité de cet identifiant entre APK signés doit être vérifiée sur appareils réels avant activation du plafond en production.
- L'état Auth hébergé (signup libre) n'a pas été lu ni modifié dans le Dashboard. Le fichier config ne configure que l'environnement local.
- La procédure de remise du mot de passe temporaire à l'utilisateur doit être opérée par un canal sécurisé hors SMS; l'API ne le transmet pas automatiquement.

## 3. Prompt 0.5 — Offline-first et synchronisation

### Livrables préparés

- SQLite local : `local-schema/sync_queue.sql` et `local-schema/offline_records.sql`.
- Room : entités, DAO transactionnels, stockage de sept espaces métier, checkpoint d'horloge, écriture transactionnelle cache + outbox.
- WorkManager : contraintes réseau, lots de 1 à 50, bail de traitement, reprise automatique et backoff exponentiel.
- Edge Function `sync-batch` et migration `20261102110000_prompt_05_offline_sync.sql`.
- Moteur de référence Python pour idempotence, coupure réseau, conflits, append-only, corrections et période de grâce.
- Politique hors connexion : Essentiel/Pro 7 jours; Réseau 14 jours; alerte jours 1–3; avertissement avant échéance; accès métier restreint à échéance, sans effacer les données locales.
- Contrats PostgreSQL de vérification pour les lots 0.4 et 0.5.

### Règles métier et techniques

- L'UUID `operation_id` est créé sur l'appareil une seule fois et conservé à chaque reprise.
- Le lot serveur est limité à 50 opérations. Les reçus empêchent de traiter deux fois une même mutation (organisation + appareil + UUID).
- Le serveur attribue les dates et versions; l'heure locale du téléphone ne choisit jamais le gagnant d'un conflit.
- La première création effectivement acceptée côté serveur gagne pour une même clé métier. Une création concurrente ultérieure reçoit `SERVER_RECORD_WINS`; un update avec une version de base périmée reçoit `STALE_BASE_VERSION`.
- Les opérations rejetées deviennent `dead_letter`; les conflits restent visibles pour résolution/reclassement; les erreurs transitoires sont retentées avec le même identifiant.
- Les transactions sources issues de SMS sont immuables, même si le drapeau client `immutable_source` est omis. Une correction ajoute un nouveau document, doit fournir un motif et écrit un audit avec acteur, instant, avant et après.
- Les payloads sont vérifiés côté client et serveur et ne doivent contenir ni SMS brut, ni PIN/OTP, mot de passe, jeton ou secret.
- Le contrôle d'horloge s'appuie sur le dernier temps serveur, l'heure murale et `elapsedRealtime`; un recul détecté déclenche l'état `CLOCK_ROLLBACK`.

## 4. Dépendances et ordre de recette

Les migrations doivent être exécutées uniquement sur une base PostgreSQL/Supabase **jetable locale** dans cet ordre :

1. `20261101130000_prompt_02_shared_foundation.sql`
2. `20261101130100_prompt_02_subscriptions_and_payments.sql`
3. `20261101130200_prompt_02_cross_cutting.sql`
4. `20261101130300_prompt_03_security_rls.sql`
5. `20261102100000_prompt_04_admin_provisioning.sql`
6. `20261102110000_prompt_05_offline_sync.sql`

Exécuter ensuite les tests de contrat 0.2, 0.3, 0.4 et 0.5, puis les scénarios avec fixtures et `ROLLBACK`. Les fichiers de contrat 0.4/0.5 sont :

- `supabase/tests/20261102100000_prompt_04_admin_provisioning_contract.sql`
- `supabase/tests/20261102110000_prompt_05_offline_sync_contract.sql`

Les scénarios RLS 0.3 présents dans le dépôt doivent également être exécutés sur ce moteur avant un verdict d'intégration complet.

## 5. État réel des services distants à la reprise

Le projet `fbdunsplvopdekniyfhx` est `ACTIVE_HEALTHY` et utilise PostgreSQL 17.11. Son historique distant contient toujours uniquement les migrations 0001–0007; les migrations 0.2/0.3/0.4/0.5 restent absentes. Les dix tables publiques héritées sont toujours les seules observées; aucune Edge Function n'était déployée lors du contrôle. L'objet de branche Supabase nommé `main` reste signalé `MIGRATIONS_FAILED` alors que le projet principal est sain.

Le Security Advisor distant n'a retourné aucune alerte au moment du contrôle. Le Performance Advisor signale huit index inutilisés à titre informatif. Cela ne certifie pas la nouvelle migration, les nouveaux endpoints ou les paramètres Auth hébergés.

**Aucune migration, donnée, configuration Auth, Edge Function, branche, publication ou déploiement distant n'a été modifié par ce lot.**

## 6. Verdict

| Domaine | État | Preuve / réserve |
|---|---|---|
| Modèle local Prompt 0.4 | Vert | 5 tests SQLite de référence |
| Artefacts/configuration 0.4–0.5 | Vert | Tests statiques, cohérence ressources FR/EN et fichiers |
| Moteur de référence Prompt 0.5 | Vert | Tests SQLite Python, pas PostgreSQL |
| Contrat Room / DDL local | Vert statique | Comparaison des colonnes et exécution DDL SQLite |
| Migration PostgreSQL 0.4 | Non vérifiée | Contrat SQL livré, moteur PG absent |
| Migration PostgreSQL 0.5 | Non vérifiée | Contrat SQL livré, moteur PG absent |
| Supabase Auth / RLS hébergé | Non vérifié | Aucune migration ni configuration hébergée modifiée |
| Edge Functions Deno | Non compilées/testées | Deno absent, fichiers préparés |
| Build Android 7 APK | Non exécuté | Wrapper/Gradle/SDK absents |
| Intégration UI des sept apps | À faire | Pas de wiring dans MainActivity/Application |

**Conclusion :** préparation 0.4 et démarrage 0.5 livrés dans ce patch; les tests de modèle/structure sont verts. Le feu vert intégration/production reste conditionné à la recette PostgreSQL locale, à l'exécution Edge/Deno, à la compilation Android et à l'intégration des sept applications. Il serait inexact d'annoncer le prompt 0.5 « entièrement vert » à ce stade.
