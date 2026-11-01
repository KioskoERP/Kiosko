# Audit de conformité du code — Prompts 0–1 / Kiosko

Date : 2026-11-01  
Branche : `main`  
Périmètre de cette passe : code et configuration effectivement présents dans le dépôt, pas les seules déclarations documentaires.  
Verdict : **NON VERT — socle applicatif encore largement non implémenté**.

## Échelle
- **Conforme** : code présent et preuve de test vérifiable.
- **Partiellement conforme** : une partie du comportement existe, le reste manque ou n'est pas prouvé.
- **Non conforme** : le code présent contredit explicitement une exigence.
- **Non implémenté** : aucun code fonctionnel correspondant n'a été trouvé.
- **Non vérifié** : code/configuration présent, mais preuve de test insuffisante.

## Matrice de traçabilité — constats code

| Exigence | Preuve dans le dépôt | Verdict code | Réalignement / preuve attendue |
|---|---|---|---|
| Prompt 0.1 — Android natif Kotlin | `app/build.gradle.kts` applique Android + Kotlin; `MainActivity.kt` Compose | Partiellement conforme | Garder Kotlin/Compose; compléter architecture et modules |
| Prompt 0.1 — monorepo, 7 apps distinctes + socle partagé | `settings.gradle.kts` n'inclut que `:app`; namespace et applicationId uniques `com.kiosko` | Non implémenté | Définir modules de 7 APK et core partagé, IDs/noms/ressources propres |
| Prompt 0.1 — FR/EN, aucune chaîne UI codée en dur | `values/strings.xml`, `values-en/strings.xml`; starter utilise ressources | Partiellement conforme | Contrôle automatisé des chaînes et couverture de chaque module |
| Prompt 0.1 — Android seulement, gratuit, offline-first | SDK Android configuré; aucune logique métier offline démontrée | Non vérifié / non implémenté | Dépendances licenciées, Room, outbox, WorkManager et tests hors ligne |
| Prompt 0.1 — confidentialité OTP/PIN | Manifest actuel ne déclare pas de permission SMS; aucun parseur SMS trouvé | Partiellement conforme (absence de collecte actuelle, pas de garantie fonctionnelle) | Tests de non-extraction/non-persistance/non-transmission sur corpus et code SMS |
| Prompt 0.2 — schéma commun et migrations | `supabase/migrations/0001..0007`, `local-schema/sync_queue.sql`; dictionnaire marqué draft | Partiellement conforme | Traçabilité exigence→migration, revue des contraintes/RLS, tests multi-tenant |
| Prompt 1.1 — réception SMS, filtrage expéditeur, parseur versionné, champs métier | Aucun receiver/permission/parser métier dans l'arborescence Android examinée | Non implémenté | Ne pas écrire de règles de parsing sans corpus anonymisé réel; créer tests dès corpus disponible |
| Prompt 1.2 — cohérence solde, déduplication, messages désordonnés, « À classer » | Aucun domaine transaction/SMS ni tests correspondants trouvé | Non implémenté | Domain model + règles déterministes + tests duplication/ordre |
| Prompt 1.5 — import de rattrapage, déduplication, limite 2 appareils/point | Aucun flux d'import ni gestion appareils dans l'app starter | Non implémenté | Implémenter avec tests de reprise et contrainte serveur |
| Prompt 1.6 — dashboard, clôture, float, seuils, alertes sans PIN | `MainActivity.kt` est un écran Compose starter avec bouton placeholder | Non implémenté | Écrans et use cases métier + tests seuil/notification unique |
| Prompt 1.12 — prévisions IA, anomalies, coach, rappels, briefing, sauvegarde/restauration | Aucun code fonctionnel identifié | Non implémenté | Prioriser règles explicables locales; tests fictifs et restauration simulée |
| Prompt 1.13 — BI/admin, recette et dossier de tests | Aucun module BI/recette ni suite de tests métier identifiée | Non implémenté | Matrice de recette par cahier, preuves et rapport de couverture |
| Build Android reproductible | Configuration Gradle présente; build non exécuté dans cette passe | Non vérifié | Exécuter `./gradlew assembleDebug` et tests; enregistrer sortie exacte |

## Contrôles de contradiction effectués
- `settings.gradle.kts` : seul `:app` est inclus; contradiction factuelle avec la structure cible validée de sept APK + noyau partagé.
- `app/build.gradle.kts` : `applicationId = "com.kiosko"` et `namespace = "com.kiosko"`; un seul identifiant applicatif configuré.
- `MainActivity.kt` : action principale commentée comme placeholder; aucune navigation ou fonctionnalité métier n'est reliée.
- `AndroidManifest.xml` : aucune permission SMS déclarée à ce stade. Ce n'est pas une violation en soi; le besoin SMS Kiosko n'est simplement pas implémenté.
- `local-schema/sync_queue.sql` : structure d'outbox présente, mais ne prouve pas qu'elle est utilisée par une application Android.

## Bloqueurs de preuve
1. Aucun corpus SMS anonymisé réel fourni : parsing réseau/opérateur reste bloqué, conformément à la consigne.
2. Aucun test RLS de bout en bout avec deux JWT Auth distincts n'est enregistré : isolation inter-tenant non vérifiée.
3. Aucun résultat de build/test Android n'est disponible dans cette passe.
4. Les exigences détaillées des prompts et du cahier Kiosko doivent être couvertes exhaustivement, puis les six autres applications auditées sur leur propre cahier.

## Prochaine correction technique
1. Extraire et transformer les exigences exactes en identifiants stables.
2. Créer les sept modules APK et le socle partagé sans dupliquer la logique.
3. Ajouter tests unitaires de base, puis implémenter les verticales une par une en reliant chaque changement à la matrice.
4. Exécuter les builds/tests à chaque lot; ne déclarer « conforme » qu'avec preuve.
