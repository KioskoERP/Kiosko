# Kiosko

Famille de sept applications Android partageant un noyau commun et un backend Supabase.

## Socle commun

- **0.1 — Cadrage technique :** Kotlin/Compose, monorepo, sept applications, Room/WorkManager, identifiants Android, licences et distribution privée APK. Décisions : `docs/DECISIONS_TECHNIQUES_0.1.md`.
- **0.2 — Schéma partagé :** migrations additives horodatées, 21 tables nouvelles, trois tables historiques étendues, file `sync_queue`, dictionnaire et ressources FR/EN. Rejeu des migrations confirmé en CI locale PostgreSQL 17 ; contrat pgTAP corrigé dans ce lot.
- **0.3 — Sécurité/RLS :** 33 tables sous RLS, 35 policies, helpers privés, deux wrappers RPC invoker, portées organisation/point et récupération de paiement. Scénario RLS mère renforcé avec garde sur le rôle effectif et diagnostic des helpers ; résultat final à confirmer par test.
- **0.4–0.7 :** provisionnement administrateur, offline-first/synchronisation, notifications, WhatsApp préparé et briefings.
- **0.8–0.9 :** règles d'abonnement/paiement, thèmes, composants, langues et typographies Montserrat/Poppins/Nunito. Poppins est récupérée au build et vérifiée par empreinte Git amont ; le script Gradle a été corrigé, build Android complet encore à valider.
- **0.10–0.13 :** PWA admin/MFA, contrôles de signature/version APK au démarrage et en synchronisation, exports marqués, assistant local et page de téléchargement des sept applications. Le typage des payloads JSON de `admin-console` est renforcé ; vérification Deno complète encore à effectuer.

## Architecture et versions de référence

- Android natif Kotlin, Jetpack Compose, Room et WorkManager.
- Monorepo : `:app` (Kiosko), `:core:shared` et six modules `:apps:*`.
- Distribution privée directe par APK ; aucune release publique par défaut.
- Matrice de référence décidée en 0.1 : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26. Le workflow précédent utilisait Gradle 8.13 et Android API 35 ; la compatibilité finale de cette matrice reste à confirmer.
- Identifiants : `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`.

## État de validation

**Statut global : JAUNE — corrections intégrées, validations à relancer après autorisation.**

Derniers résultats GitHub Actions audités (3 novembre 2026) :
- PostgreSQL 17 — run [41610909761](https://github.com/KioskoERP/Kiosko/actions/runs/41610909761) : démarrage et rejeu des migrations réussis ; pgTAP échoue encore sur une ambiguïté `table_name` du test 0.2 et sur la visibilité du scénario RLS mère 0.3 (5 lignes au lieu de 2).
- Android — run [41610819244](https://github.com/KioskoERP/Kiosko/actions/runs/41610819244) : compilation du script Gradle échoue sur les imports Java `security` / `net` et `readBytes`. Ce lot corrige ces références ; les builds des sept APK ne sont pas encore prouvés.
- Edge Functions — run [41611082988](https://github.com/KioskoERP/Kiosko/actions/runs/41611082988) : 30 erreurs de typage dans `supabase/functions/admin-console/index.ts`, dues aux objets JSON imbriqués et à `body.payload`. Ce lot ajoute une validation JSON récursive et un rétrécissement explicite des types.

Les 3 workflows ne sont donc pas encore certifiés verts. Aucune exécution complète après les corrections de ce commit n'est revendiquée. Les corrections sont préparées sur `main` avec un commit `[skip ci]` afin de ne pas relancer automatiquement les workflows ; une exécution manuelle nécessite une autorisation explicite.

Les APK restent non publiés ; aucune URL/hash de release ni signature de production n'est revendiquée. Aucune migration n'a été appliquée à Supabase distant.

## Journal et règles

- Journal unique : `docs/EXECUTION_BASELINE.md`.
- Règles d'exécution : `ASSISTANT_EXECUTION_RULES.md`.
- Branche autorisée : `main` uniquement, aucune branche ni PR GitHub.
- Aucune CI, aucun déploiement Vercel, aucune publication APK ni mutation Supabase de production sans autorisation écrite spécifique.
