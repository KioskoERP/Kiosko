# FICHIER DE PASSATION — Kiosko — Prompts 0.10 à 0.13 — 2 novembre 2026

## 1. Fait

- **0.10 — Admin web :** PWA FR/EN, connexion e-mail/mot de passe + TOTP/AAL2, contrôle global `platform_admin`, tableau à six indicateurs agrégés SQL, paiements en file, fiches clients, actions d'abonnement, création d'accès, réglages, promotions, réseaux, règles parser et incidents de signature.
- **0.11 — APK et exports :** R8/obfuscation, garde de signature/version côté sync, calcul local de l'empreinte de certificat Android, scripts de build/fingerprint, procédure de keystore hors dépôt, exports XLSX et PDF marqués, partage PDF par feuille Android/WhatsApp.
- **0.12 — IA locale :** moteur de prévision, saisonnalité hebdomadaire simple, détection d'anomalie, score pondéré, coach justifié, adapters des sept applications, questions hors ligne, saisie vocale FR/EN, sanitisation stricte des données numériques et endpoint distant optionnel.
- **0.13 — Distribution :** manifeste de sept applications, logos, page locale bilingue générée, guides Android générique/Samsung/Xiaomi/Transsion, politique de mise à jour au démarrage et cache hors ligne de la dernière politique vérifiée.
- Les écritures admin de paiement, prolongation/suspension/réactivation, cadeaux, settings/catalogues, codes promo et inscription de release signée sont exécutées par des fonctions SQL transactionnelles et auditées.
- La page statique n'a pas été publiée ; aucune migration n'a été appliquée ; aucun APK n'a été signé ou publié.

## 2. Fichiers créés ou modifiés

- `admin-web/` : `index.html`, `styles.css`, `manifest.webmanifest`, `sw.js`, `config.example.js`, `src/admin.js`, `i18n/fr.json`, `i18n/en.json`, `icons/admin-192.png`, `icons/admin-512.png`.
- `supabase/migrations/20261102150000_prompt_10_admin_console.sql`.
- `supabase/migrations/20261102160000_prompt_11_apk_security_exports.sql`.
- `supabase/functions/admin-console/index.ts`.
- `supabase/functions/admin-provision-account/index.ts` (chemin d'appel AAL2 conservé).
- `supabase/functions/sync-batch/index.ts` (contrôle version + certificat avant sync).
- `supabase/functions/ai-insights/index.ts`.
- `supabase/functions/app-version-check/index.ts` et `supabase/config.toml`.
- `core/shared/src/main/java/com/naxa/core/ai/` : `LocalInsightEngine.kt`, `AssistantPayloadSanitizer.kt`, `OfflineQuestionCatalog.kt`, `OfflineQuestionAnswerer.kt`, `ProductMetricAdapters.kt`, `LocalAssistantScreen.kt`, `AndroidVoiceQuestionInput.kt`, `AssistantApiClient.kt`.
- `core/shared/src/main/java/com/naxa/core/security/` : `AndroidBuildAttestation.kt`, `AppBuildPolicy.kt`.
- `core/shared/src/main/java/com/naxa/core/distribution/` : `AppVersionPolicy.kt`, `RemoteAppVersionChecker.kt`.
- `core/shared/src/main/java/com/naxa/core/exports/` : `ExportStamp.kt`, `XlsxExportWriter.kt`, `AndroidPdfExportWriter.kt`, `ShareExport.kt`.
- `core/shared/src/main/java/com/naxa/core/offline/OfflineSyncWorker.kt`, `KioskoOfflineBootstrap.kt`.
- `core/shared/src/main/java/com/naxa/core/ui/ProductAppRoot.kt`.
- Les `build.gradle.kts`, `proguard-rules.pro` et `MainActivity.kt` des sept applications.
- `scripts/build-private-apks.sh`, `scripts/fingerprint-apks.sh`, `scripts/generate-download-page.py`.
- `distribution/manifest.json`, `distribution/assets/`, `distribution/site/` (HTML, CSS, JS, logos et guides SVG générés).
- `docs/KEYSTORE_OPERATIONS_0.11.md`, `docs/ADMIN_WEB_SETUP_0.10.md`, `docs/EXECUTION_0.10_0.13_TESTS.md`, ce fichier de passation, tests de contrat.

## 3. Tables, fonctions et écrans

Tables 0.10 : `network_catalog`, `admin_settings`, `admin_audit_events`, `admin_subscription_gifts`, ajout de `payments.recognition_status`.

Tables 0.11 : `apk_signing_keys`, `app_signature_incidents`; extensions de `app_versions` avec certificat, URL et note de release.

Fonctions RPC (schémas `private` + wrappers service-role selon la migration) : `admin_gift_subscription_months`, `admin_review_payment`, `admin_dashboard_metrics`, `admin_client_subscription_action`, `admin_update_plans`, `admin_save_settings`, `admin_save_technical_catalog`, `admin_register_signed_release`, `admin_save_promo_code`.

Edge Functions : `admin-console`, `sync-batch`, `ai-insights`, `app-version-check`, réutilisation de `admin-provision-account`.

Écrans : connexion MFA; dashboard KPI + incidents de signature; file de paiements; clients et création d'accès; réglages prix/promos; catalogues techniques; métadonnées de release. Écrans Android réutilisables : assistant local, blocage mise à jour; fonctions d'export PDF/XLSX.

## 4. Décisions techniques retenues

- Service-role key uniquement côté Edge Function, jamais dans la PWA ou dans les APK.
- MFA TOTP, exigence AAL2 et vérification de rôle global à chaque action admin.
- Les écritures admin sensibles et leurs audits sont atomiques via RPC SQL. Le provisionnement conserve le JWT de session AAL2 original.
- Cadeaux limités au budget annuel organisation déjà imposé par 0.8 (maximum trois mois, réservations incluses).
- Empreinte du certificat lue via `PackageManager`, envoyée à chaque sync par le worker, comparaison avec la clé active ET le certificat de la version précise ; l'incident doit être journalisé avant refus.
- Les secrets de keystore restent externes au dépôt. Aucun keystore, mot de passe, signature, hash ou URL de release réelle n'est inventé.
- Le moteur local est toujours disponible ; le fournisseur IA distant est optionnel et doit recevoir uniquement des agrégats numériques allowlistés et finis (NaN/Infinity refusés).
- La page de distribution présente sept fiches mais marque explicitement chaque APK non publié tant que les métadonnées signées manquent.

## 5. Points ouverts et questions

- La migration 0.10 dépend de toutes les migrations 0.2–0.9 et la migration 0.11 dépend de 0.10. Elles ne sont pas appliquées et n'ont pas été testées sur PostgreSQL 17.
- Le bootstrap `KioskoOfflineBootstrap.install` n'est pas appelé dans les sept classes `Application` (et le projet ne fournit pas encore de fournisseur de token Auth intégré dans ces entry points). Ainsi, l'attestation est codée dans le worker mais l'envoi effectif par les applications en production n'est pas démontré.
- Le build Android, Compose, Room/KAPT, manifest merge, PDF Android et partage réel n'ont pas été exécutés faute d'outils Android/Gradle/ADB.
- Le parcours d’interface Chromium avec faux client Supabase a été exécuté : connexion, écran TOTP/AAL2 simulé, six KPI, paiement, clients et sauvegardes de réglages/catalogues passent. Le banc retire la CSP uniquement du fixture en mémoire et ne teste pas le réseau, Supabase Auth, le TOTP réel, l’origine `ADMIN_ALLOWED_ORIGIN` ni le rôle `platform_admin` dans un environnement Supabase. La navigation Chromium vers un serveur localhost est bloquée dans cet environnement.
- L'API IA en ligne est générique et optionnelle ; aucun fournisseur gratuit et aucune clé n'ont été configurés. Le mode hors ligne et l'allowlist sont testés localement.
- `LocalAssistantScreen` est maintenant affiché dans `ProductAppRoot`, appelé par les sept activités. Les valeurs métier restent `emptyMap()` car les repositories métier sont encore des placeholders ; le texte utilisateur indique explicitement que les agrégats ne sont pas encore connectés.
- Le hash envoyé par l'application détecte les re-signatures et packages ordinaires, mais ne constitue pas une attestation matérielle inviolable : un appareil compromis peut falsifier une valeur cliente.
- Aucun APK signé existe encore ; le keystore, les sauvegardes physiques, APK SHA-256, certificat et URLs de téléchargement sont à fournir après build local.
- Le HEAD de départ du lot sur GitHub `main` était `e97ce539b434728556afebe567623edfe5185628`. Les livrables cumulés 0.4–0.13 sont inclus dans le commit d'intégration issu de ce HEAD ; ne pas réintroduire l'ancien snapshot du dépôt ni ses migrations `0001–0003` par-dessus les migrations horodatées existantes.

**Verdict :** les contrôles locaux exécutables listés dans `docs/EXECUTION_0.10_0.13_TESTS.md` sont verts. Les prompts 0.10–0.13 restent **jaunes au niveau intégration** et ne peuvent pas être certifiés globalement verts sans PostgreSQL, build Android, tests appareil, Edge Functions et recette PWA.

## 6. Prochain prompt recommandé

Prompt **0.14 — recette d'intégration et raccordement runtime**, après incorporation séquentielle des patchs 0.4–0.13 sur un clone de `main` et disponibilité d'un environnement local PostgreSQL/Android.

## 7. Actions demandant un accord explicite

- Le commit/push GitHub `main` est autorisé et effectué pour le lot d'intégration ; aucune CI n'a été déclenchée.
- Les migrations peuvent être exécutées sur une branche Supabase temporaire après accord explicite sur le coût horaire de 0,01344 USD ; aucune application en production n'est autorisée.
- Déploiement/remplacement des Edge Functions.
- Publication/hébergement de la PWA ou page de téléchargement.
- Build, signature, publication ou diffusion d'APK.
- Toute dépense ou activation d'un fournisseur IA tiers.

La livraison de code 0.10–0.13 est intégrée ; la recette PostgreSQL/Android/Deno/Auth et le raccordement des données métier restent des critères d'intégration non validés.
