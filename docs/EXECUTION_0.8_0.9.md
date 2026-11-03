# Exécution consolidée — Prompts 0.8 et 0.9 — 2 novembre 2026

## Résumé

Ce lot est une archive cumulative de patchs locaux pour le socle partagé des sept applications Kiosko, Bootik, Zipple, NAXA Services, CotiZ, Loyable et NAXA Hotel. Il contient les correctifs précédents 0.4–0.8 ainsi que le design system et le branchement statique du Prompt 0.9.

- **Prompt 0.8 :** moteur local d'abonnement, tarification et gate d'accès, migration préparée, tests Kotlin/Python et parcours de demande de paiement à validation humaine. Se reporter à `docs/PASSATION_0.8.md` et au rapport de tests pour les réserves d'environnement et d'intégration.
- **Prompt 0.9 :** palettes exactes, couleurs sémantiques, tests de contraste, composants partagés, langue initiale FR/EN, formatters XAF/date et branchement des sept activités via `ProductAppRoot`. Montserrat et Nunito sont embarquées ; Poppins est provisionnée par une tâche Gradle dont l'empreinte amont est épinglée. Elle est utilisée par Compose et est prévue dans les ressources APK/AAB générées au build. L'exécution du build reste à confirmer.
- **Tests :** 175/175 tests Python réexécutés pour cette livraison ; 10/10 assertions JVM 0.7 et 29/29 assertions JVM 0.8 réexécutées avec `kotlinc`.
- **Intégration Android :** branchement vérifié statiquement, mais aucun build APK ni test sur appareil n'a été exécuté faute de Gradle/Android SDK.

## Ordre des migrations

Les migrations préparées 0.2 à 0.8 conservent l'ordre consigné précédemment. Le Prompt 0.9 n'ajoute aucune migration SQL. Aucune migration n'a été appliquée à Supabase hébergé.

## Rapports détaillés

- `docs/RESULTATS_TESTS_0.8_0.9.md`
- `docs/PASSATION_0.8.md`
- `docs/PASSATION_0.9.md`
- `fonts/README.md`

## Gouvernance

Patch de fichiers uniquement. Aucun push, branche, PR, CI, migration distante, déploiement, publication APK ou dépense. Les captures d'émulateur et le build Android restent à exécuter dans un environnement Android local équipé. L'approvisionnement Poppins est maintenant automatisé et vérifié par empreinte au build ; il faut encore exécuter Gradle afin de constater la ressource générée et son inclusion effective dans l'APK.
