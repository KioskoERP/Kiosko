# Kiosko — Continuité d'exécution

Mise à jour : 2 novembre 2026.

## Dernier lot intégré

Les lots 0.4–0.13 sont intégrés au dépôt `KioskoERP/Kiosko` sur `main`, à partir du HEAD `e97ce539b434728556afebe567623edfe5185628`.

- 0.4–0.7 : provisionnement administrateur/Auth, offline-first, notifications, WhatsApp/briefings.
- 0.8–0.9 : abonnements/paiements, thèmes/langues, Montserrat/Nunito et Poppins provisionnée au build.
- 0.10 : PWA admin FR/EN, MFA TOTP/AAL2, rôle `platform_admin`, six KPI agrégés, paiements, clients, abonnements, réglages/catalogues et audit.
- 0.11 : R8, vérification d'empreinte certificat + version installée au démarrage et en synchronisation, exports PDF/XLSX marqués, scripts de build/fingerprint.
- 0.12 : moteur local d'insights, prévisions/anomalies/score/coach, questions hors ligne, voix FR/EN ; l'écran assistant est raccordé au shell commun des sept apps. Les métriques restent explicitement indisponibles jusqu'au raccordement des repositories métier.
- 0.13 : manifeste et page statique de téléchargement de sept applications, guides Android, politique de mise à jour et cache de dernière politique vérifiée.

## Preuves locales réexécutées

193/193 tests Python PASS ; contrat JVM pur PASS ; 19 fichiers TypeScript transpilés syntaxiquement ; 20 fichiers Python compilés ; 4 fichiers XML du patch parsés (21 fichiers XML historiques sont restés inchangés) dans l'arbre fusionné ; 2 JS et 2 scripts shell validés ; génération site 7/7 ; parcours Chromium simulé avec client Supabase factice PASS. Voir `docs/EXECUTION_0.10_0.13_TESTS.md`.

## Réserves réelles

- PostgreSQL 17 : migrations 0.2–0.11 non exécutées sur un environnement temporaire.
- Android : Gradle/Wrapper et Android SDK non disponibles ici ; APK, Compose, Room/KAPT, R8, PDF Android et partage sur appareil non vérifiés.
- Poppins : récupération épinglée par SHA et automatisée au build, non exécutée dans ce workspace.
- Deno : transpilation syntaxique seulement ; pas de `deno check` ni runtime Edge.
- Auth : TOTP/AAL2 testé en simulation UI, pas contre Supabase Auth réel.
- IA : écran et moteur local présents ; les repositories métier des sept applications ne fournissent pas encore les agrégats allowlistés. Aucun fournisseur distant ni secret IA n'est configuré.
- Distribution : sept fiches présentes ; aucun APK signé, certificat, hash réel ou URL de release n'est inventé ou publié.
- Le contrôle d'empreinte au démarrage n'est pas une attestation matérielle inviolable ; un appareil compromis peut falsifier une valeur cliente.

## Reprise de recette

1. Créer une branche Supabase temporaire après accord explicite sur le coût (actuellement 0,01344 USD/heure), puis exécuter les migrations préparées 0.2–0.11 dans l'ordre et les contrats SQL ; ne jamais les appliquer à la production dans cette étape.
2. Compiler les sept APK dans un environnement Android équipé, fournir Poppins depuis l'artefact vérifié ou depuis un cache de build, puis vérifier Compose/Room/KAPT/R8/manifestes.
3. Exécuter `deno check` et les tests des Edge Functions, puis une recette PWA/Auth/MFA réelle sur l'environnement temporaire.
4. Brancher les sources métier locales des sept apps aux adaptateurs d'IA et valider sur fixtures de données réalistes.
5. Préparer keystore de production hors dépôt et comparer certificat/hash réels ; garder tous les APK non publiés.

## Gouvernance

L'autorisation écrite couvre intégration, corrections, commit/push sur `main` et essais sur environnement temporaire. Elle exclut explicitement publication APK, déploiement Vercel et mise en production. Aucun workflow CI n'a été lancé. La création de la branche Supabase temporaire reste conditionnée à l'accord sur le coût horaire ci-dessus.
