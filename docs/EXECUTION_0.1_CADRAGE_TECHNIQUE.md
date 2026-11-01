# Exécution 0.1 — cadrage technique et architecture

Date : 2026-11-01  
Source normative identifiée : `Prompt/Prompts_00_Socle_commun.pdf` dans le dépôt; texte source correspondant dans l'archive fournie : `Prompts_version_texte_TXT_2/Prompts_00_Socle_commun.txt`.  
Périmètre strict : prompt commun 0.1 uniquement.

## Résultat

<badge>TERMINÉ — LIVRABLE DOCUMENTAIRE</badge>

Le livrable complet est [docs/DECISIONS_TECHNIQUES_0.1.md](DECISIONS_TECHNIQUES_0.1.md). Il répond aux six travaux du prompt 0.1 :
1. Comparaison Kotlin natif / Flutter / Capacitor et recommandation Kotlin natif.
2. Comparaison monorepo / dépôts séparés et recommandation monorepo.
3. Conventions de nommage, FR/EN, thèmes par jetons, erreurs, journaux et versionnement.
4. Identifiants des sept applications.
5. Bibliothèques gratuites retenues avec licences et réserves.
6. Document de décisions et questions restantes.

## Décisions retenues

- Android natif Kotlin, Jetpack Compose et AndroidX.
- Un dépôt monorepo, un noyau partagé, sept modules d'application indépendants.
- Identifiants Android existants conservés comme cibles.
- Room pour le stockage local, WorkManager pour le travail persistant, BroadcastReceiver natif pour la réception SMS.
- ZXing + CameraX, Tesseract, Vosk, API PDF Android et Vico pour les besoins listés.
- Version de référence proposée : JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.
- Gestion SMS soumise à la politique et à l'approbation Play; permission uniquement dans les applications dont la fonction principale la justifie.

## Modifications effectuées

- Créé `docs/DECISIONS_TECHNIQUES_0.1.md`.
- Repris le texte du prompt source depuis l'archive fournie et lié le PDF versionné dans le dépôt.
- Corrigé le rapport précédent qui déclarait à tort le prompt source introuvable.

## Code et contrôles

Aucun code ni configuration Gradle modifiés : le prompt 0.1 impose explicitement « sans écrire de code » et exige l'accord du porteur avant de passer au prompt 0.2. Aucune migration, mutation Supabase, CI, build, ni déploiement lancé. Cette absence de code est la consigne du prompt, pas un blocage d'exécution.

## Questions à trancher avant implémentation ultérieure

1. Distribution Google Play, APK direct privé, ou les deux ?
2. Confirmation que les sept identifiants Android existants sont définitifs.
3. Confirmation du maintien de minSdk 26 après validation des téléphones cibles.

## État final

**Prompt 0.1 terminé sur le plan documentaire.** Le dossier de décisions a été créé; le code/configuration sera modifié seulement après accord écrit. Le prochain prompt prévu est 0.2 — Schéma de données commun.
