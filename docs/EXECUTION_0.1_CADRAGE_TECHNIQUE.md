# Exécution 0.1 — cadrage technique et architecture

Date : 2026-11-01  
Source normative : `Prompt/Prompts_00_Socle_commun.pdf` et `Prompts_00_Socle_commun.txt` (version texte de l'archive fournie).  
État : **TERMINÉ**.

## Livrable
- Décisions complètes : [docs/DECISIONS_TECHNIQUES_0.1.md](DECISIONS_TECHNIQUES_0.1.md)
- Fichier de passation : [docs/PASSATION_0.1.md](PASSATION_0.1.md)

## Travaux terminés
1. Comparaison de Kotlin natif, Flutter et Capacitor, avec dix points motivant Kotlin natif pour la réception SMS, les traitements de fond et les téléphones d'entrée de gamme.
2. Comparaison monorepo / dépôts séparés et choix du monorepo.
3. Structure cible du dépôt, sept modules d'applications, noyau partagé, saveurs `dev`, `staging`, `prod` et types `debug` / `release`.
4. Conventions de nommage, ressources FR/EN, thème par jetons, erreurs, journaux et versionnement via `app_versions`.
5. Sept identifiants Android repris des configurations Gradle réelles et retenus.
6. Bibliothèques gratuites pour scan, OCR, voix, PDF et graphiques, avec licences identifiées.
7. Versions de référence de la chaîne Android définies.
8. Distribution privée directe par APK intégrée comme choix de distribution.

## Décisions retenues
- Kotlin natif, Jetpack Compose, Room et WorkManager.
- Monorepo avec noyau partagé et sept modules autonomes.
- IDs : `com.naxa.kiosko`, `com.naxa.bootik`, `com.naxa.zipple`, `com.naxa.services`, `com.naxa.cotiz`, `com.naxa.loyable`, `com.naxa.hotel`.
- JDK 17, Gradle 9.6.0, AGP 9.5.0, Kotlin 2.4.21, compile/target SDK 36, min SDK 26.
- APK privés signés et mis à jour par application.
- Sécurité PIN/OTP du prompt commun conservée comme règle projet indépendante du canal de distribution.

## Fichiers du dépôt
- `docs/DECISIONS_TECHNIQUES_0.1.md`
- `docs/PASSATION_0.1.md`
- `docs/EXECUTION_0.1_CADRAGE_TECHNIQUE.md`
- `docs/EXECUTION_BASELINE.md`
- `docs/MATRICE_TRAÇABILITE_INITIALE.md`
- `README.md`
- `STATUS.md`
- `CONTINUITY.md`
- `docs/audit-contradictoire-prompts-00-01.md`
- `docs/code-conformity-audit-prompts-00-01-kiosko.md`

## Clôture
**PROMPT 0.1 TERMINÉ.** Le document de décisions et le fichier de passation sont livrés. Le prompt 0.2 est la prochaine étape et commence après l'accord écrit du porteur.
