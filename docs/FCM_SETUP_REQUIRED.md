# Configuration Firebase Cloud Messaging — Prompt 0.6

## État

Le code Android FCM et le dispatch serveur HTTP v1 sont préparés. Le service Cloud Messaging est affiché **sans coût** dans la grille officielle Firebase ; cela ne rend pas automatiquement gratuits les autres produits Firebase/Google Cloud. Aucun projet Firebase n'a été créé ici et aucun identifiant réel n'est inventé.

## Sept enregistrements Android requis

Enregistrer les sept `applicationId` ci-dessous dans un même projet Firebase, puis télécharger un `google-services.json` distinct pour chacun :

| Application | `applicationId` | Emplacement attendu |
|---|---|---|
| Kiosko | `com.naxa.kiosko` | `app/google-services.json` |
| Bootik | `com.naxa.bootik` | `apps/bootik/google-services.json` |
| Zipple | `com.naxa.zipple` | `apps/zipple/google-services.json` |
| NAXA Services | `com.naxa.services` | `apps/naxa-services/google-services.json` |
| CotiZ | `com.naxa.cotiz` | `apps/cotiz/google-services.json` |
| Loyable | `com.naxa.loyable` | `apps/loyable/google-services.json` |
| NAXA Hotel | `com.naxa.hotel` | `apps/naxa-hotel/google-services.json` |

Les fichiers Gradle activent le plugin Google Services uniquement si le fichier correspondant existe dans le module concerné. En son absence, l'application conserve les notifications locales et le centre local, mais ne reçoit pas de push FCM.

## Secrets serveur uniquement

À injecter dans les secrets de l'environnement de recette/déploiement (pas dans les APK, ni dans Git) :

- `FCM_SERVICE_ACCOUNT_JSON` : JSON du compte de service Google Cloud, avec le droit minimal d'envoi FCM HTTP v1 ;
- `SUPABASE_URL` ;
- `SUPABASE_ANON_KEY` ;
- `SUPABASE_SERVICE_ROLE_KEY`.

La clé privée Google et `SUPABASE_SERVICE_ROLE_KEY` restent exclusivement côté serveur. La fonction `notification-dispatch` est configurée avec `verify_jwt = false` uniquement parce qu'elle vérifie elle-même une égalité stricte du bearer avec la clé de service ; elle doit rester inaccessible aux clients. Les autres fonctions notification exigent un JWT utilisateur et vérifient la session Auth courante ainsi que l'association appareil/session.

## Déclenchement serveur

La migration ajoute un trigger qui crée les livraisons par appareil à la création d'une notification. Le dispatcher dépile les lignes arrivées à échéance et applique le backoff/retry. Il faut un déclencheur interne récurrent (par exemple chaque minute), configuré dans l'environnement serveur à l'aide d'un mécanisme qui conserve le secret hors de la base et hors des clients. Aucun ordonnanceur ni secret n'est installé par ce patch.

Les alertes non critiques respectent préférences et heures calmes ; les alertes critiques passent outre ces filtres. Le payload FCM ne transporte que l'identifiant de notification, la clé opaque d'événement, la catégorie et les clés de traduction. Le contenu métier, les données de paiement, les coordonnées et les secrets ne sont pas transmis dans le push.

## Cycle de session Android

Après le login, appeler `NotificationRuntime.install(...)` avec l'identité applicative et le `AccessTokenProvider` de la session active, puis `NotificationRuntime.onSessionActivated()`. Cette dernière synchronise l'inbox et les préférences.

Avant le sign-out, appeler et attendre le succès de `NotificationRuntime.revokeFcmTokenBeforeLogout()`. Cette action efface le jeton côté serveur et met fin aux livraisons en attente pour cet appareil. Ne pas contourner la révocation en cas de panne réseau.

## Permissions Android

La permission `POST_NOTIFICATIONS` est déclarée dans le manifeste partagé et demandée par `NotificationSetupWizard` au premier lancement, ainsi que depuis `NotificationHealthScreen`, sur Android 13/API 33 et plus. Une installation neuve sous Android 13+ ne reçoit pas de notifications visibles avant accord de l'utilisateur. Les canaux Android (Critique, Opérations, Abonnement, Information et Coaching IA) sont créés sur Android 8/API 26 et plus.

## Recette réelle requise

1. Enregistrer les sept applications dans Firebase et ajouter leurs fichiers réels.
2. Configurer les secrets serveur et un déclencheur récurrent sécurisé.
3. Appliquer les migrations uniquement dans une base de recette autorisée, dans l'ordre du README.
4. Déployer les fonctions dans l'environnement autorisé, puis valider en appareil réel : jeton initial, rotation, révocation logout, push foreground/background/cold start, permission refusée, heures calmes, alerte critique et accusés reçus/lus/action faite.
