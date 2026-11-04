# Exécution — Authentification, session et mode hors connexion Kiosko

Date : 4 novembre 2026  
Branche : `main`  
Dernier commit applicatif couvert par le build Android en cours : `04f8e4b1e065f0ccaec709ec140084ab34177a7f`.

## Objectif de cette tranche

Mettre en place le parcours validé :

1. Connexion par numéro et mot de passe.
2. Changement obligatoire du mot de passe provisoire.
3. Liste serveur des seuls points de vente autorisés et actifs pour l'application Kiosko.
4. Sélection du point de vente.
5. Rattachement du terminal au point de vente et à la session Supabase.
6. Création du PIN local protégé par Android Keystore.
7. Déverrouillage local hors connexion.
8. Verrouillage après inactivité (30 minutes par défaut et délai configurable).
9. Conservation des opérations locales et reprise par l'outbox existante.

## Changements intégrés sur `main`

### Serveur et base

- `supabase/functions/managed-login/index.ts` : authentifie l'utilisateur sans exiger de terminal, d'organisation ou de point de vente dans la requête initiale.
- `supabase/migrations/20261104132000_kiosko_login_outlet_selection.sql` : ajoute un résolveur privé des points de vente autorisés par `auth.uid()`, rôles actifs, état de compte, abonnement et code application ; wrapper public en `SECURITY INVOKER`.
- `supabase/tests/20261104132000_kiosko_login_outlet_selection_contract.sql` : contrat pgTAP sur l'existence, la sécurité et les privilèges de la nouvelle RPC.
- `supabase/config.toml` : `managed-login` est explicitement accessible avant authentification ; `complete-first-password-change` exige toujours un JWT.

### Android

- `KioskoManagedAuthClient.kt` : appels login, changement du premier mot de passe, refresh de jeton et rattachement du terminal après sélection.
- `KioskoAuthSessionVault.kt` : session et jetons stockés sous forme chiffrée AES-GCM, avec clé non exportable Android Keystore.
- `KioskoAuthenticationGate.kt` : écrans login, changement de mot de passe, sélection du point de vente, création du PIN, déverrouillage et verrouillage après inactivité.
- `KioskoSessionLockPolicy.kt` et `KioskoSessionSecuritySettings.kt` : choix 1, 5, 10, 15, 30 ou 60 minutes ; option de verrouillage à chaque sortie ; 30 minutes par défaut.
- `LocalUnlockPinVault.kt` : PIN quatre chiffres, HMAC-SHA256 avec clé Android Keystore et temporisation progressive après plusieurs erreurs.
- `EncryptedDatabaseSupport.kt` et `KioskoOfflineDatabaseFactory` : SQLCipher pour Room 2 ; clé de base protégée par Android Keystore ; migration prudente de l'ancienne base SQLite avec validation d'intégrité et récupération sur interruption.
- `ProductAppRoot.kt` : le workspace Kiosko est derrière le nouveau gate. Les autres applications conservent leur shell actuel.
- Ressources FR/EN pour les écrans et les erreurs.

### Licence

- `docs/THIRD_PARTY_LICENSES.md` contient le texte BSD-style de SQLCipher Community Edition 4.20.0.
- L'avis doit encore être rendu consultable directement dans les écrans de licences de toutes les applications qui embarquent le module partagé.

## Preuves de validation déjà obtenues

- PostgreSQL 17, run [41836577743](https://github.com/KioskoERP/Kiosko/actions/runs/41836577743), commit `3c41f174a4ceb7d156c8c3b51d52fd9fb77fa01ba` (la référence exacte du run est enregistrée par GitHub) : migrations, 28 tests pgTAP et lint SQL **SUCCÈS**. Le contrat de sélection des points de vente est inclus.
- Deno, run [41836555607](https://github.com/KioskoERP/Kiosko/actions/runs/41836555607), commit `1d51ca16fb01a0c3cf31efe3574a00da11758f13` : 17 entrypoints Edge Functions **SUCCÈS**.

## Validation Android en cours

- Workflow [41838039064](https://github.com/KioskoERP/Kiosko/actions/runs/41838039064) : build des sept applications, APK debug et release minifiés, tests JVM et vérification des signatures.
- Commit testé : `04f8e4b1e065f0ccaec709ec140084ab34177a7f`.
- À la dernière vérification, le job Gradle était encore en cours ; aucun résultat final ne doit être présumé.

## Limites de validation

Même après un build Android vert, les points suivants exigent encore une recette sur appareils réels :

- conversion d'une base Room déjà existante et conservation de toutes ses lignes ;
- redémarrage/interruption pendant la conversion SQLCipher ;
- PIN et verrouillage lors de l'inactivité, du retour d'arrière-plan et du redémarrage ;
- expiration/refresh du jeton, révocation distante du terminal et refus de synchronisation ;
- mode avion, perte réseau, reprise WorkManager et absence de doublons ;
- stockage exporté : la base SQLCipher exportée n'inclut pas la clé Android Keystore et ne constitue pas, à elle seule, une archive restaurable sur un autre appareil.

Les migrations et fonctions ont été validées en PostgreSQL local/CI, puis leur présence a été observée sur le projet Supabase lié après le push, via l'intégration GitHub–Supabase. Aucun appel manuel à `apply_migration` ou `deploy_edge_function` n'a été effectué.

**État provisoire : serveur validé ; code Android intégré ; build Android en attente ; recette appareil non effectuée.**


## Vérification de la liaison Supabase — 4 novembre 2026

Une lecture du projet Supabase lié au dépôt a confirmé :
- projet `fbdunsplvopdekniyfhx`, état `ACTIVE_HEALTHY`, Postgres 17 ; une seule branche Supabase apparaît, `main`, marquée `is_default=true` ; aucun projet de preview séparé n'a été retourné ;
- migration distante `20261104132000_kiosko_login_outlet_selection` présente dans l'historique de migrations ;
- Edge Function `managed-login` active, `verify_jwt=false`, et `complete-first-password-change` active, `verify_jwt=true`.

Ces états distants sont apparus après les commits GitHub via l'intégration GitHub–Supabase du dépôt. Aucun appel manuel à `apply_migration` ou `deploy_edge_function` n'a été effectué pendant cette session. Cela montre néanmoins que les pushes sur `main` peuvent avoir des effets sur le projet Supabase lié : avant d'ajouter d'autres migrations ou changements Edge, vérifier et traiter ce projet comme l'environnement principal relié au dépôt, pas comme une base de test isolée.

La présence des migrations et fonctions ne constitue pas une recette fonctionnelle : le login réel, la sélection par un utilisateur réel, le changement de mot de passe provisoire, l'enregistrement d'appareil et les refus RLS n'ont pas encore été testés sur ce projet.


## Correctifs d'authentification — 4 novembre 2026, 13:46 UTC

- `managed-login` : regex E.164 corrigée (un seul antislash devant le +) ; validation du jeton par `auth.getUser(access_token)` explicite.
- `complete-first-password-change` : validation explicite du JWT ; vérification que `must_change_password=true` ; mise à jour du mot de passe uniquement pour l'utilisateur issu du JWT validé via `admin.updateUserById` ; finalisation du verrou par le RPC serveur. Aucun identifiant utilisateur issu du corps de requête n'est utilisé.
- Deno 17 entrypoints : PASS sur le commit `e150d7cb9487a6ea744b8d1fa3f7687f7a7978c1`, run [41840778431](https://github.com/KioskoERP/Kiosko/actions/runs/41840778431).
- Supabase lié : versions 2 des fonctions `managed-login` et `complete-first-password-change` observées après propagation GitHub–Supabase. La première expose la regex E.164 corrigée et l'appel getUser avec JWT explicite ; la deuxième valide le JWT, le verrou provisoire et l'identité avant la mise à jour du mot de passe.
- PostgreSQL run [41840778442](https://github.com/KioskoERP/Kiosko/actions/runs/41840778442) : en attente/exécution ; aucun résultat final revendiqué à l'instant de cette note.
- Android run [41838039064](https://github.com/KioskoERP/Kiosko/actions/runs/41838039064) : toujours bloqué à l'étape Gradle (run started 13:26 UTC, dernier updated_at observé 13:27 UTC), aucun verdict ni journal final récupérable. Ne pas déclarer le build vert.
- Le changement de mot de passe provisoire a nécessité une correction du contrat Edge : `updateUser()` ne doit pas dépendre d'une session implicite non persistée. La fonction serveur utilise désormais l'identité du JWT contrôlé, jamais un user_id fourni par le client.
