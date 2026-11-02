# Résultats consolidés — Prompts 0.4, 0.5, 0.6 et 0.7

**Date :** 2 novembre 2026  
**Périmètre :** patch local `Kiosko_0.4_0.7_patch`.  
**Verdict local :** PASS — 117/117 tests Python, 10 assertions Kotlin JVM, 6 instructions SQL de migration Room 2→3 exécutées en SQLite mémoire et parité exacte de 182 clés FR/EN.

## 1. Suite Python consolidée

Commande exécutée à la racine du patch :

```bash
python -m unittest discover -s local-schema/tests -v
```

Résultat observé :

```text
Ran 117 tests in 0.130s
OK
```

| Fichier | Tests | Résultat |
|---|---:|---|
| `test_contract_artifacts.py` | 10 | PASS |
| `test_offline_engine.py` | 13 | PASS |
| `test_prompt_04_model.py` | 5 | PASS |
| `test_prompt_06_contract.py` | 29 | PASS |
| `test_prompt_06_notifications.py` | 19 | PASS |
| `test_prompt_07_whatsapp_briefings.py` | 41 | PASS |
| **Total** | **117** | **PASS** |

### Couverture Prompt 0.7

- `wa.me` : hôte HTTPS, chemin sans numéro, décodage aller-retour, espaces, caractères réservés et UTF-8.
- Sécurité : PIN, OTP, code de vérification, mot de passe, code numérique non libellé et numéro camerounais/international refusés.
- Formatage : montant XAF groupé et entier, année autorisée, montant à plusieurs groupes (par exemple `250 000 000 F`) non confondu avec un numéro mobile.
- Templates : variables obligatoires, valeur absente, variable inconnue, injection d'un OTP et limites de taille.
- Briefing : quatre catégories, ordre stable, contrat des sept applications, absence d'activité, rejet de données sensibles et doublons.
- Calendrier : 07:00, horaire soir configurable, prochaine occurrence locale et rejet des heures impossibles.
- SQLite : quatre tables locales, clés d'idempotence du run et contraintes de temps/locale.
- Room 2→3 : les six instructions SQL littérales du `Migration(2,3)` Android ont été extraites du fichier Kotlin puis exécutées dans une base SQLite en mémoire ; tables, colonnes et index vérifiés.
- WorkManager : contrat statique pour tâches uniques OneTime, délai initial, KEEP/REPLACE/APPEND_OR_REPLACE, restauration après démarrage et changement de fuseau.
- SQL : présence des deux tables, RLS, six policies propres, grant authenticated et absence de SELECT anon contrôlés statiquement.

## 2. Contrôle Kotlin JVM

Fichiers compilés :

- `WhatsAppMessageSecurity.kt`
- `WhatsAppTemplateEngine.kt`
- `BriefingEngine.kt`
- `BriefingSchedule.kt`
- `local-schema/tests/kotlin/Prompt07JvmContract.kt`

Commande :

```bash
kotlinc core/shared/src/main/java/com/naxa/core/briefing/WhatsAppMessageSecurity.kt \
  core/shared/src/main/java/com/naxa/core/briefing/WhatsAppTemplateEngine.kt \
  core/shared/src/main/java/com/naxa/core/briefing/BriefingEngine.kt \
  core/shared/src/main/java/com/naxa/core/briefing/BriefingSchedule.kt \
  local-schema/tests/kotlin/Prompt07JvmContract.kt \
  -include-runtime -d /tmp/prompt07-tests.jar
java -jar /tmp/prompt07-tests.jar
```

Résultat observé : **PROMPT_07_JVM_ASSERTIONS=10**, toutes réussies. Ce test compile les moteurs purs mais pas les classes dépendant du SDK Android, Room ou WorkManager.

## 3. Ressources Android

- `values/strings.xml` et `values-en/strings.xml` sont des XML valides.
- **182 clés françaises et 182 clés anglaises** avec parité exacte.
- Les titres des quatre sections de chacune des sept apps sont présents dans les deux langues.

## 4. Contrôles non exécutés — ne pas marquer verts

| Contrôle | Raison | État |
|---|---|---|
| Migration et contrats PostgreSQL 0.2→0.7 | `psql`, Docker et PostgreSQL jetable absents | À exécuter |
| RLS/Auth réels 0.3/0.4 et policies 0.7 | Nécessitent PostgreSQL, fixtures et rôles | À exécuter |
| Deno runtime des 16 Edge Functions | `deno` absent ; le Prompt 0.7 ne modifie pas de fonction TypeScript | Non exécuté pour ce lot |
| Compilation Android / Room KAPT / Compose / APK | Gradle, Gradle Wrapper, Android SDK et `adb` absents | À exécuter |
| Exécution réelle WorkManager | Android runtime/emulator absent ; le contrat est vérifié statiquement | À exécuter |
| Test appareil de notification locale | Pas d'émulateur ou appareil Android attaché | À exécuter |
| Test WhatsApp réel | Aucun envoi automatisé ; le contact picker doit être vérifié sur appareil avec WhatsApp installé | À tester manuellement |
| Données métier réelles de sept applications | Les `MainActivity` source sont encore des placeholders et les repositories produit doivent appeler `publishLocalSections` | À intégrer |
| Synchronisation réseau préférences/templates 0.7 | Schéma et champs `pending_sync` prêts, runtime de synchronisation à raccorder | À intégrer |

**Conclusion :** le cœur demandé au Prompt 0.7 est au vert sur les contrôles locaux exécutés. Ce n'est pas un feu vert Android d'intégration, PostgreSQL ou production. Le patch ne marque aucune vérification externe non exécutée comme réussie.
