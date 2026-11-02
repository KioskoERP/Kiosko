# Polices embarquées — Prompt 0.9

Trois familles sous SIL Open Font License 1.1 sont utilisées par le thème Compose partagé :

- `core/shared/src/main/res/font/montserrat_regular.otf` — Montserrat Regular, embarquée et utilisée pour les titres et la hiérarchie visuelle.
- `core/shared/src/main/res/font/nunito_regular.otf` — Nunito Regular, embarquée et utilisée pour le corps secondaire et les contrôles.
- `poppins_regular.ttf` — Poppins Regular (Indian Type Foundry, Ninad Kale et Jonny Pinhorn), intégrée comme ressource Android générée par `core/shared/build.gradle.kts`.

## Provisionnement et fonctionnement hors connexion

La police Poppins est récupérée **pendant la compilation**, jamais au lancement de l'application. La tâche Gradle `fetchPrompt09Poppins`, dépendance de `preBuild`, télécharge le fichier officiel depuis le dépôt `google/fonts`, vérifie la signature TrueType et l'empreinte Git blob SHA-1 épinglée (`0bda228ade88b0bb5aac7da2c881d0c3f64d0817`), puis le place dans `core/shared/build/generated/prompt09Fonts/res/font/poppins_regular.ttf`. Android fusionne ce répertoire de ressources dans l'APK/AAB. Les applications installées embarquent donc la police et n'ont aucun besoin réseau pour l'afficher.

Deux sources HTTPS officielles sont essayées. En environnement sans accès réseau, le développeur peut fournir une copie officielle en définissant `POPPINS_FONT_FILE=/chemin/Poppins-Regular.ttf` ou `-PpoppinsFontFile=/chemin/Poppins-Regular.ttf`. Ce fichier est soumis à la même validation. Si ni le réseau ni une copie valide ne sont disponibles, la compilation échoue explicitement au lieu de générer un APK sans Poppins. Une ressource mise en cache n'est acceptée que si son empreinte Git correspond exactement au fichier amont attendu.

Source officielle : https://github.com/google/fonts/tree/main/ofl/poppins
Licence : `fonts/licenses/OFL-1.1.txt`.
