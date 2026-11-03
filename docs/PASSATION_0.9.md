# FICHIER DE PASSATION — Kiosko — Prompt 0.9 — 2 novembre 2026

## 1. Fait

- Les sept palettes de marque sont présentes avec les codes hexadécimaux exacts du prompt, y compris les deux accents supplémentaires CotiZ.
- Le mode clair est défini par défaut pour Kiosko, Bootik, Zipple, CotiZ, Loyable et NAXA Hotel ; NAXA Services démarre en mode sombre ; chaque utilisateur peut changer le mode depuis les préférences locales.
- Les couleurs sémantiques succès `#197A33`, alerte `#C62828` et avertissement `#8F5400` sont fournies avec premier plan contrasté ; les liens calculent une variante vérifiée WCAG AA.
- Les composants communs gros boutons, lignes de liste, champs de formulaire, états icône/libellé et indicateurs de synchronisation sont dans `core/shared`.
- Les sept `MainActivity` appellent maintenant `ProductAppRoot`, qui applique thème, langue et préférence clair/sombre depuis le noyau partagé.
- Le choix initial FR/EN présélectionne la langue du téléphone (Français sinon English), le choix explicite est mémorisé localement et reste modifiable dans les préférences.
- Les formatters XAF et date sont localisés ; le fuseau des dates métier est `Africa/Douala`.
- Les fichiers OpenType Montserrat Regular et Nunito Regular sont embarqués ; Poppins Regular est provisionnée par `fetchPrompt09Poppins`, vérifiée par empreinte amont et ajoutée aux ressources générées avant la fusion Android. La police est référencée/utilisée par Compose ; une fois le package construit, les trois polices sont locales à l'application.
- Les deux maquettes Kiosko clair et NAXA Services sombre sont conservées comme previews de référence, et non présentées comme captures Android.
- Les tests Python 0.9 de palettes, contraste, parité de ressources, branchement des sept activités et intégration source des trois familles de police sont passés (voir rapport 175/175). L'intégrité des fichiers Montserrat/Nunito a été testée directement ; Poppins est verrouillée par le Git blob SHA amont dans la tâche Gradle.

## 2. Fichiers créés ou modifiés

- `app/src/main/java/com/kiosko/MainActivity.kt`
- `apps/bootik/src/main/java/com/naxa/bootik/MainActivity.kt`
- `apps/zipple/src/main/java/com/naxa/zipple/MainActivity.kt`
- `apps/naxa-services/src/main/java/com/naxa/services/MainActivity.kt`
- `apps/cotiz/src/main/java/com/naxa/cotiz/MainActivity.kt`
- `apps/loyable/src/main/java/com/naxa/loyable/MainActivity.kt`
- `apps/naxa-hotel/src/main/java/com/naxa/hotel/MainActivity.kt`
- `core/shared/build.gradle.kts`
- `core/shared/src/main/java/com/naxa/core/ui/ProductAppRoot.kt`
- `core/shared/src/main/java/com/naxa/core/ui/theme/AppAppearanceRepository.kt`
- `core/shared/src/main/java/com/naxa/core/ui/theme/ProductPalette.kt`
- `core/shared/src/main/java/com/naxa/core/ui/theme/ProductTheme.kt`
- `core/shared/src/main/java/com/naxa/core/ui/components/SharedComponents.kt`
- `core/shared/src/main/java/com/naxa/core/ui/components/BrandLinkText.kt`
- `core/shared/src/main/java/com/naxa/core/ui/localization/AppLocaleRepository.kt`
- `core/shared/src/main/java/com/naxa/core/ui/localization/LanguageSelectionScreen.kt`
- `core/shared/src/main/java/com/naxa/core/ui/localization/LanguageSettingsSection.kt`
- `core/shared/src/main/res/font/montserrat_regular.otf`
- `core/shared/src/main/res/font/nunito_regular.otf`
- `core/shared/src/main/res/values/strings.xml`
- `core/shared/src/main/res/values-en/strings.xml`
- `fonts/licenses/OFL-1.1.txt`
- `fonts/README.md`
- `local-schema/theme_palette.json`
- `local-schema/tests/test_prompt_09_design.py`
- `local-schema/tests/test_prompt_09_app_integration.py`
- `local-schema/tests/test_prompt_09_font_assets.py`
- `preview/kiosko_theme_preview.png`
- `preview/naxa_services_theme_preview.png`
- `preview/README.md`

## 3. Tables, fonctions et écrans

- Aucune table, migration SQL ou fonction PostgreSQL n'est nécessaire pour le Prompt 0.9.
- Thèmes Compose : `ProductTheme`, `KioskoTheme`, `BootikTheme`, `ZippleTheme`, `NaxaServicesTheme`, `CotiZTheme`, `LoyableTheme`, `NaxaHotelTheme`.
- Palette/accessibilité : `ProductPalettes`, `accessibleForeground`, `accessibleLinkColor`, `SemanticStatusColor`.
- Apparence : `AppAppearanceRepository`, préférence clair/sombre conservée par application.
- Langue : `AppLocaleRepository`, `LocalizedAppContent`, `LocalizedFormatters`, `FirstLaunchLanguageScreen`, `LanguageSettingsSection`.
- Racine partagée : `ProductAppRoot`, appelée par les sept activités Android.
- Composants : `LargePrimaryButton`, `SemanticStatusLabel`, `SyncStateIndicator`, `LargeInputField`, `SimpleSettingsSection`, `SharedListRow`, `BrandLinkText`.

## 4. Décisions techniques

- Montserrat et Nunito sont incorporées dans les ressources source. Poppins est générée dans le dossier de ressources du build par Gradle avant `preBuild`, après téléchargement HTTPS ou utilisation d'un fichier local explicitement fourni. La validation utilise la signature TrueType et le Git blob SHA `0bda228ade88b0bb5aac7da2c881d0c3f64d0817`. Après compilation, Poppins est embarquée dans l'APK/AAB et ne nécessite pas de réseau à l'exécution.
- Montserrat est utilisée pour la hiérarchie des titres ; Poppins pour certains titres, le corps principal et les labels ; Nunito pour le corps secondaire et les contrôles. Les poids non fournis sont synthétisés par Compose à partir des polices régulières.
- Poppins est référencée par `R.font.poppins_regular` et utilisée par Compose. `core/shared/build.gradle.kts` provisionne la ressource générée avant `preBuild`, depuis `google/fonts`, après validation de la signature TrueType et du Git blob SHA `0bda228ade88b0bb5aac7da2c881d0c3f64d0817`. Le binaire n'est pas commité dans cette archive source ; il est récupéré au build et empaqueté dans l'APK/AAB. L'exécution Gradle/Android reste à confirmer dans un environnement équipé.
- Les préférences de langue et d'apparence sont stockées localement dans les SharedPreferences du noyau ; aucune migration distante ou synchronisation n'est requise.
- Les aperçus PNG restent des maquettes statiques de référence ; ils ne constituent pas des captures prises depuis un émulateur.

## 5. Points ouverts et questions

- **Poppins — intégration source : VERT.** La récupération officielle, la vérification d'empreinte, la génération de ressource avant `preBuild`, l'option d'approvisionnement hors ligne (`POPPINS_FONT_FILE` ou `-PpoppinsFontFile`) et l'usage Compose sont câblés et couverts par les tests Python. Le build Android réel reste à lancer pour vérifier que l'AGP exécute la tâche et inclut le fichier dans l'APK/AAB.
- Le code d'intégration aux sept activités est vérifié statiquement, mais la compilation Gradle/Android, Compose, resources et l'exécution sur appareil n'ont pas été possibles dans cet environnement (pas de Gradle Wrapper/Gradle ni Android SDK).
- Les deux previews n'ont pas été remplacées par des captures d'émulateur/appareil.

**Verdict :** le point Poppins (source/automatisation/typographie/tests statiques) est **VERT**. Le Prompt 0.9 global reste **JAUNE** tant que `:core:shared:preBuild`, les APK/AAB et le test sur appareil n'ont pas été exécutés dans un environnement Android équipé.

## 6. Prochain prompt recommandé

Prompt **0.10 — Espace admin web de base**, après fermeture des points ouverts ci-dessus ou avec une passation explicite de ces réserves.

## 7. Actions qui demandent mon accord explicite

Aucun push GitHub, branche, PR, workflow CI, mise en ligne, déploiement, migration Supabase, publication APK ou dépense n'a été effectué. Chacune de ces actions reste soumise à un accord écrit spécifique.

Étape terminée. J'attends ton accord avant de passer à la suivante.
