# FICHIER DE PASSATION — Socle commun — Prompt 0.1 — 2026-11-01

## 1. Fait
- Choix de pile arrêté : Android natif Kotlin, Jetpack Compose, Room et WorkManager.
- Comparaison Kotlin / Flutter / Capacitor terminée, centrée sur la réception SMS et les téléphones modestes.
- Organisation monorepo retenue : un noyau partagé et sept applications indépendantes.
- Structure cible, dimensions de build et types de build définis.
- Sept identifiants Android repris du dépôt et retenus.
- Conventions de nommage, FR/EN, jetons de thème, erreurs, journaux et versions définies.
- Bibliothèques gratuites et licences documentées.
- Versions de référence de compilation fixées.
- Distribution privée par APK retenue.

## 2. Fichiers créés ou modifiés
- `docs/DECISIONS_TECHNIQUES_0.1.md` — document de décisions complet.
- `docs/PASSATION_0.1.md` — présent fichier.
- `docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md` — compte rendu de réalisation.
- `docs/EXECUTION_BASELINE.md` — journal d'exécution courant.
- `docs/MATRICE_TRAÇABILITE_INITIALE.md` — matrice des exigences.
- `README.md`, `STATUS.md`, `CONTINUITY.md` — résumés alignés sur la décision 0.1.
- `docs/audit-contradictoire-prompts-00-01.md` et `docs/code-conformity-audit-prompts-00-01-kiosko.md` — corrections des anciennes affirmations factuellement erronées.

## 3. Tables, fonctions et écrans créés
- Aucun objet applicatif ou SQL n'est créé par le prompt 0.1.
- Contrat de versionnement défini pour la table future `app_versions`.
- Aucun écran métier n'est livré dans cette étape de cadrage.

## 4. Décisions techniques retenues et raisons
- Kotlin natif : accès direct aux API Android SMS, Room et WorkManager; évite les ponts plugins sur le chemin critique.
- Monorepo : mutualise sécurité, stockage, UI, synchronisation et contrats tout en conservant sept APK séparés.
- Identifiants : conserve les sept `applicationId` déjà présents pour protéger la continuité de mise à jour.
- Distribution : APK privés directs, selon la décision du porteur.
- Versions cibles : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target 36, min 26.
- Sécurité SMS : aucune lecture, conservation, transmission ou affichage de PIN/OTP; les SMS qui en contiennent sont ignorés.

## 5. Points ouverts et questions
- Aucun point ouvert ne bloque la clôture de 0.1.
- Le porteur pourra demander ultérieurement un changement des identifiants Android ou de minSdk s'il souhaite modifier la compatibilité ou les canaux de mise à jour.

## 6. Prochain prompt recommandé
- **Prompt 0.2 — Schéma de données commun** : rédiger les migrations SQL ordonnées non appliquées, le dictionnaire de données et la description de la file locale `sync_queue`.

## 7. Actions demandant accord explicite
- Passer au prompt 0.2 : accord écrit du porteur.
- Toute application de migration Supabase, déploiement, publication, action CI, dépense ou modification distante : accord écrit spécifique.
- Le travail documentaire et la préparation de fichiers locaux au dépôt se poursuivent sur `main`, sans branche ni PR.

**Étape terminée. J'attends ton accord avant de passer à la suivante.**
