# Kiosko

Famille de sept applications Android partageant un noyau commun et un backend Supabase.

## Socle commun

- **0.1 — Cadrage technique :** Kotlin/Compose, monorepo, sept applications, Room/WorkManager, identifiants Android, licences et distribution privée APK. Décisions : `docs/DECISIONS_TECHNIQUES_0.1.md`.
- **0.2 — Schéma partagé :** migrations additives horodatées, 21 tables nouvelles, trois tables historiques étendues, file `sync_queue`, dictionnaire et ressources FR/EN. Rapport : `docs/EXECUTION_0.2_SCHEMA_DONNEES.md`.
- **0.3 — Sécurité/RLS :** 33 tables sous RLS, 35 policies, helpers privés, deux wrappers RPC invoker, portées organisation/point et récupération de paiement. Rapport : `docs/EXECUTION_0.3_SECURITE_RLS.md`.
- **0.4–0.7 :** provisionnement administrateur, offline-first/synchronisation, notifications, WhatsApp préparé et briefings.
- **0.8–0.9 :** règles d'abonnement/paiement, thèmes, composants, langues et typographies Montserrat/Poppins/Nunito. Poppins est récupérée au build et vérifiée par empreinte Git amont.
- **0.10–0.13 :** PWA admin/MFA, contrôles de signature/version APK au démarrage et en synchronisation, exports marqués, assistant local et page de téléchargement des sept applications.

## Architecture et versions de référence

- Android natif Kotlin, Jetpack Compose, Room et WorkManager.
- Monorepo : `:app` (Kiosko), `:core:shared` et six modules `:apps:*`.
- Distribution privée directe par APK ; aucune release publique par défaut.
- Matrice de référence décidée en 0.1 : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26. La compilation Android réelle reste à confirmer dans un environnement équipé.
- Identifiants : `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`.

## État de validation

Les contrôles locaux reproductibles du bundle 0.4–0.13 passent : **193/193 tests Python**, contrat JVM pur, contrôles syntaxiques TypeScript/JavaScript/Python/XML/shell, génération de la page **7/7** et parcours Chromium admin simulé. L'assistant hors ligne est maintenant visible depuis le shell partagé des sept applications ; ses métriques métier restent explicitement « non disponibles » tant que les repositories réels ne les alimentent pas. Voir `docs/EXECUTION_0.10_0.13_TESTS.md` et `docs/PASSATION_0.10_0.13_2026-11-02.md`.

**Statut global : JAUNE — recette d'intégration restante.** Les migrations 0.2–0.11 sont préparées dans le dépôt ; elles ne doivent être exécutées que dans un environnement de test. Aucun test PostgreSQL 17, build Android/Gradle, type-check/runtime Deno ou parcours Supabase Auth/MFA réel n'est revendiqué. Les APK restent non signés/non publiés ; les URLs et SHA-256 de release restent nulles.

## Journal et règles

- Journal unique : `docs/EXECUTION_BASELINE.md`.
- Règles d'exécution : `ASSISTANT_EXECUTION_RULES.md`.
- Branche autorisée : `main` uniquement, aucune branche ni PR GitHub.
- L'intégration 0.4–0.13 est préparée à partir du HEAD `e97ce539b434728556afebe567623edfe5185628`; le commit d'intégration est consultable dans l'historique `main`.
- Aucune CI, aucun déploiement Vercel, aucune publication APK ni mutation Supabase de production n'est autorisé par la demande actuelle.
