# Résultats de tests — Prompts 0.8 et 0.9 — 2 novembre 2026

## Verdict de cette livraison

- **Suite Python locale consolidée : PASS, 175/175 tests** lors de la réexécution de ce correctif.
- **Contrats JVM purs : PASS, 10/10 assertions Prompt 0.7 et 29/29 assertions Prompt 0.8**, réexécutées dans cette passe avec `kotlinc` et Java.
- **Migrations Room :** validations SQLite mémoire rapportées précédemment (2→3 : 6 instructions ; 3→4 : 2 instructions).
- **Ressources FR/EN, design 0.9 et intégration des sept activités : PASS statique** dans la suite Python.
- **Polices 0.9 :** Montserrat/Nunito embarquées ; **l'intégration source Poppins est maintenant PASS** : ressource Compose référencée, génération Android avant `preBuild`, récupération officielle et vérification de l'empreinte Git blob épinglée.
- **Build Android/APK et test sur appareil : NON EXÉCUTÉS** (aucun Gradle/Wrapper ni Android SDK/émulateur disponible). Le passage de la tâche Gradle et l'inclusion effective de Poppins dans un APK ne sont donc pas certifiés par cette session.

## Correctif Poppins appliqué

`core/shared/build.gradle.kts` définit `fetchPrompt09Poppins`, dépendance de `preBuild`. La tâche :

1. récupère `Poppins-Regular.ttf` depuis deux URL HTTPS du dépôt officiel `google/fonts` ;
2. rejette les réponses trop petites ou dont la signature n'est pas TrueType ;
3. calcule le Git blob SHA-1 (SHA-1 de `blob <taille>\0` suivi des octets) et exige la valeur `0bda228ade88b0bb5aac7da2c881d0c3f64d0817` ;
4. écrit la ressource générée à `core/shared/build/generated/prompt09Fonts/res/font/poppins_regular.ttf` ;
5. enregistre le répertoire généré comme ressource Android du module partagé.

`ProductTheme.kt` utilise Poppins pour `titleMedium`, `titleSmall`, `bodyLarge` et `labelLarge`, Montserrat pour les titres/display et Nunito pour les autres styles de corps/contrôles. Le téléchargement n'a lieu qu'au build ; l'application installée utilise la ressource intégrée à son package et n'a pas besoin d'Internet pour le rendu des polices. Si GitHub n'est pas accessible et qu'aucun fichier mis en cache et vérifié n'existe, le build échoue explicitement au lieu de produire silencieusement une application sans Poppins.

## Résultats exécutés dans cette passe

| Contrôle | Résultat |
|---|---:|
| `python -m unittest discover -s local-schema/tests -v` | **175/175 PASS** après correction du test Compose hérité |
| Vérification Poppins source (Gradle/Compose/README) | **4/4 PASS** |
| Polices locales Montserrat/Nunito via fontTools | PASS |
| Build Gradle `:core:shared:preBuild` | Non exécuté : Gradle/Wrapper indisponible |
| Compilation Android / APK / AAB | Non exécutée : Android SDK indisponible |
| Installation / capture appareil | Non exécutée : émulateur/appareil non disponible |

## Références et limites

- Source amont : https://github.com/google/fonts/tree/main/ofl/poppins
- Git blob SHA épinglé : `0bda228ade88b0bb5aac7da2c881d0c3f64d0817`
- Licence : SIL Open Font License 1.1, `fonts/licenses/OFL-1.1.txt`.
- Les résultats historiques SQLite/XML restent décrits dans la passation antérieure ; les tests Python et JVM mentionnés comme réexécutés ici ont effectivement été relancés dans cette passe.
- Aucun push, PR, CI distant, migration Supabase hébergée, déploiement, publication APK ou action sur infrastructure de production n'a été effectué.
