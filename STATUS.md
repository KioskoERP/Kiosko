# Kiosko — Statut d'exécution

Mise à jour : 3 novembre 2026. Dépôt cible : `KioskoERP/Kiosko`, branche `main`.

## Synthèse

| Prompt | Livrable | État code/local | Réserve d'intégration |
|---|---|---|---|
| 0.1 | Cadrage technique | Terminé/documenté | Matrice de build à confirmer |
| 0.2 | Schéma commun | Migrations rejouées sur PostgreSQL 17 ; qualification `information_schema` corrigée | Vérifier le contrat pgTAP après la fin du workflow |
| 0.3 | Sécurité/RLS | Helpers/policies présents ; diagnostic de contexte et des helpers ajouté au test | Résultat pgTAP après diagnostic encore inconnu ; ne pas déclarer vert avant validation |
| 0.4 | Provisionnement/Auth | Livrables intégrés ; migration digest corrigée vers `extensions.digest()` | Auth réelle et intégration Edge/Android à valider |
| 0.5 | Offline-first/sync | Livrables intégrés, moteur de référence testé | PostgreSQL/WorkManager et sept repositories à valider |
| 0.6 | Notifications | Contrats et migration intégrés ; doublon de contrainte traité | Rejouer les tests PostgreSQL |
| 0.7 | WhatsApp/briefings | Livrables intégrés, tests locaux exécutés | Android/WorkManager et sources métier |
| 0.8 | Abonnements/paiements | Moteur local et contrat SQL préparés | Recette PostgreSQL + intégrations réelles |
| 0.9 | Thèmes/langues/design | Design system et ressources livrés ; imports Gradle/URL/readBytes corrigés | Compilation réelle des sept applications en cours dans le run Android |
| 0.10 | Console admin | PWA FR/EN, MFA TOTP/AAL2 ; payload JSON validés et typés dans `admin-console` | `deno check` 17/17 : PASS (run 41623043983) |
| 0.11 | Sécurité APK/exports | R8, attestation de certificat au démarrage et en sync ; index d'empreinte remplacé par index partiels | Build Android et tests de signature à confirmer |
| 0.12 | IA locale | Prévisions, anomalies, score, coach, Q/R hors ligne et voix FR/EN, UI raccordée au shell | Données métier des sept apps non encore branchées |
| 0.13 | Distribution | Générateur/site FR/EN, sept fiches et guides | APK signés/URL réelles avant publication |

## Validations GitHub Actions après correction (3 novembre 2026)

- [Deno — run 41623043983](https://github.com/KioskoERP/Kiosko/actions/runs/41623043983) : **SUCCÈS**. Les 17 entrypoints sont passés sous Deno 2.9.8 ; les journaux montrent chaque fichier et aucune erreur.
- [Android — run 41623039659](https://github.com/KioskoERP/Kiosko/actions/runs/41623039659) : **EN COURS**. Setup JDK 17, SDK 35, build-tools et Gradle 8.13 réussi ; compilation des sept applications encore active.
- [PostgreSQL 17 — run 41623050621](https://github.com/KioskoERP/Kiosko/actions/runs/41623050621) : **EN COURS**. Installation CLI Supabase réussie ; démarrage de la base locale éphémère actif. Rejeu des migrations, pgTAP et lint pas encore terminés.

Les runs précédents sans jobs sont des déclenchements intermédiaires invalides, non des échecs des tests du code. Les workflows ont été restaurés dans leur forme complète. La tête actuelle est `e99a1c9cd6ae87230921e2cc7159b0bf7fbdc42a`; les changements depuis `67fd01e` sont limités à trois commentaires de documentation dans les workflows.

## Contrôles locaux antérieurs

- `python -m unittest discover -s local-schema/tests -q` : 193/193 tests consignés dans le rapport précédent.
- Contrat JVM pur IA/version/signature/XLSX : PASS antérieur.
- Transpilation TypeScript, compilation syntaxique Python, XML Android, `node --check`, `bash -n`, génération page 7/7 et parcours Chromium simulé : PASS antérieurs.
- Ces contrôles ne remplacent pas le rejeu pgTAP, `deno check` ni les builds Gradle Android réels.

## Réserves réelles

**JAUNE au niveau intégration globale.** Les migrations 0.2–0.11 ont été rejouées sur une base locale PostgreSQL 17 propre lors du run 41610909761. Les tests pgTAP 0.2/0.3 ont échoué et le lint n'a pas été exécuté. Les builds Android et le type-check Deno échouent sur les révisions précédentes ; les corrections de ce lot ne sont pas encore vérifiées par CI.

Aucune recette Supabase Auth/AAL2 réelle, aucun appareil Android physique, aucun APK de production signé ou publié ne sont revendiqués.

## Gouvernance et reprise

- Branche `main` uniquement ; aucun changement de branche ni PR.
- Aucune exécution GitHub Actions après le commit de correction (commit marqué `[skip ci]`). Une exécution manuelle des workflows nécessite une autorisation écrite spécifique.
- Aucun déploiement Vercel, publication APK ou migration Supabase de production.
- La recette sur branche Supabase temporaire reste conditionnée à l'accord sur le coût horaire de 0,01344 USD/heure.
