# Kiosko — Statut d'exécution

Mise à jour : 3 novembre 2026. Dépôt cible : `KioskoERP/Kiosko`, branche `main`.

## Synthèse

| Prompt | Livrable | État code/local | Réserve d'intégration |
|---|---|---|---|
| 0.1 | Cadrage technique | Terminé/documenté | Matrice de build à confirmer |
| 0.2 | Schéma commun | Migrations 0.2–0.11 rejouées ; test de droits corrigé pour l'allowlist des SELECT RLS | Réexécuter pgTAP ; valider les privilèges sans relâcher RLS |
| 0.3 | Sécurité/RLS | Test désormais transactionnel ; SET LOCAL ROLE authenticated et claims JWT ont une portée valide | Réexécuter les scénarios et vérifier l'isolation des lignes |
| 0.4 | Provisionnement/Auth | Livrables intégrés ; migration digest corrigée vers `extensions.digest()` | Auth réelle et intégration Edge/Android à valider |
| 0.5 | Offline-first/sync | Livrables intégrés, moteur de référence testé | PostgreSQL/WorkManager et sept repositories à valider |
| 0.6 | Notifications | Contrats et migration intégrés ; doublon de contrainte traité | Rejouer les tests PostgreSQL |
| 0.7 | WhatsApp/briefings | Livrables intégrés, tests locaux exécutés | Android/WorkManager et sources métier |
| 0.8 | Abonnements/paiements | Moteur local et contrat SQL préparés | Recette PostgreSQL + intégrations réelles |
| 0.9 | Thèmes/langues/design | Imports Gradle corrigés ; compileSdk harmonisé sur 36 dans les huit modules | Réexécuter build des sept applications, tests JVM et signatures APK |
| 0.10 | Console admin | PWA FR/EN, MFA TOTP/AAL2 ; payload JSON validés et typés dans `admin-console` | `deno check` 17/17 : PASS (run 41623043983) |
| 0.11 | Sécurité APK/exports | R8, attestation de certificat au démarrage et en sync ; index d'empreinte remplacé par index partiels | Build Android et tests de signature à confirmer |
| 0.12 | IA locale | Prévisions, anomalies, score, coach, Q/R hors ligne et voix FR/EN, UI raccordée au shell | Données métier des sept apps non encore branchées |
| 0.13 | Distribution | Générateur/site FR/EN, sept fiches et guides | APK signés/URL réelles avant publication |

## Validations GitHub Actions auditées (3 novembre 2026)

- [Deno — run 41623043983](https://github.com/KioskoERP/Kiosko/actions/runs/41623043983) : **SUCCÈS**, les 17 entrypoints sont vérifiés.
- [PostgreSQL 17 — run 41623050621](https://github.com/KioskoERP/Kiosko/actions/runs/41623050621) : supabase start et le rejeu des migrations 0.2–0.11 réussissent. pgTAP échoue sur le droit SELECT authentifié attendu mais rejeté par le test 0.2, et sur le test 0.3 dont SET LOCAL ROLE était hors transaction. Le lot courant corrige ces deux causes. Lint non atteint.
- [Android — run 41623039659](https://github.com/KioskoERP/Kiosko/actions/runs/41623039659) : les étapes Gradle/JDK/SDK passent ; la compilation échoue sur AndroidX Core 1.17.0 qui exige compileSdk 36. Les huit modules et le SDK CI sont mis à niveau à 36 dans le lot courant.

Les corrections de ce lot sont poussées sur main mais aucune exécution post-correction n'est encore disponible. Le statut global reste **JAUNE**.
## Contrôles locaux antérieurs

- `python -m unittest discover -s local-schema/tests -q` : 193/193 tests consignés dans le rapport précédent.
- Contrat JVM pur IA/version/signature/XLSX : PASS antérieur.
- Transpilation TypeScript, compilation syntaxique Python, XML Android, `node --check`, `bash -n`, génération page 7/7 et parcours Chromium simulé : PASS antérieurs.
- Ces contrôles ne remplacent pas le rejeu pgTAP, `deno check` ni les builds Gradle Android réels.

## Réserves réelles

**JAUNE au niveau intégration globale.** Les migrations 0.2–0.11 ont été rejouées sur une base locale PostgreSQL 17 propre lors du run 41610909761. Les tests pgTAP 0.2/0.3 ont échoué et le lint n'a pas été exécuté. Le type-check Deno est vert ; les corrections Android (compileSdk 36) et PostgreSQL (grants explicites + transaction RLS) nécessitent une nouvelle exécution de CI.

Aucune recette Supabase Auth/AAL2 réelle, aucun appareil Android physique, aucun APK de production signé ou publié ne sont revendiqués.

## Gouvernance et reprise

- Branche `main` uniquement ; aucun changement de branche ni PR.
- Les corrections suivent les runs 41623043983, 41623039659 et 41623050621 ; une nouvelle exécution des trois workflows est nécessaire pour certifier les derniers correctifs.
- Aucun déploiement Vercel, publication APK ou migration Supabase de production.
- La recette sur branche Supabase temporaire reste conditionnée à l'accord sur le coût horaire de 0,01344 USD/heure.
