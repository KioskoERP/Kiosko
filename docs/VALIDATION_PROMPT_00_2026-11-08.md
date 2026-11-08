# Campagne de validation — Prompt 00 / socle commun

Date : 8 novembre 2026  
Dépôt : `KioskoERP/Kiosko` — branche `main`  
HEAD de référence au moment du rapport : `6898d6c1fb5a58ba471e5d6335188535ecdaa670`

## Résultats confirmés

| Contrôle | Résultat | Exécution |
|---|---|---|
| Contrats Python locaux | **271/271 PASS** | [PostgreSQL 17 run 42489800172](https://github.com/KioskoERP/Kiosko/actions/runs/42489800172), étape Python ; les tests n'ont pas changé dans le correctif SQL suivant |
| Typage Deno | **PASS, 19/19 entrypoints** | [Deno run 42489800141](https://github.com/KioskoERP/Kiosko/actions/runs/42489800141) |
| Recette navigateur admin | **PASS** | [Playwright run 42489868405](https://github.com/KioskoERP/Kiosko/actions/runs/42489868405) |
| Compilation Android, 7 applications, tests JVM et vérification de signature | **EN COURS au dernier contrôle** | [Android run 42489800194](https://github.com/KioskoERP/Kiosko/actions/runs/42489800194) |
| PostgreSQL 17 : replay des migrations, pgTAP et lint | **EN COURS au dernier contrôle** | [PostgreSQL run 42490187970](https://github.com/KioskoERP/Kiosko/actions/runs/42490187970) |

Le parcours Playwright couvre la console admin dans Chromium : connexion et MFA/AAL2 simulés, six indicateurs, revue de paiement, action client et sauvegarde des réglages/catalogues. Le client Supabase est simulé ; ce test n'est pas une preuve d'authentification réelle ni de connectivité Supabase distante.

## Anomalies découvertes et corrections poussées sur main

- Le build Android initial a révélé une double déclaration de `normalizedBody` dans `KioskoOrangeMoneySmsParser.parse`. La seconde déclaration a été supprimée ; l'usage conserve la variable normalisée déjà calculée.
- La suite Python contenait quatre contrats obsolètes : assertion de version Room 7 au lieu de 10 dans les tests Prompt 06 et 07, assertion du dispatch de récupération Prompt 1.5 qui ne correspondait plus à la forme du code, et liste de migrations Supabase qui ne contenait pas les deux migrations Prompt 1.5. Ces attentes ont été réalignées sur le code actuel ; 271 tests passent.
- Le workflow Deno exigeait exactement 17 fonctions alors que le dépôt en compte 19. Le seuil a été corrigé à 19 ; le nouveau contrôle Deno passe.
- Le premier replay PostgreSQL a atteint la migration `20261107180000_kiosko_same_sms_event_cross_device_dedupe.sql` puis a échoué sur une fonction PL/pgSQL mal délimitée (`AS $` / `$;`) et une apostrophe manquante dans le motif UUID. Le correctif des deux erreurs est poussé dans le commit `6898d6c1`; le replay PostgreSQL a été relancé sur une base locale propre.
- Le nettoyage du workflow PostgreSQL vérifie désormais la présence du CLI avant `supabase stop`, afin qu'un échec précoce d'installation ne produise pas une seconde fausse erreur de nettoyage.

## Couverture de recette et limites

- La CI Android construit sept APK debug et sept APK release minifiées avec une clé temporaire propre au runner, exécute `testDebugUnitTest` et vérifie les signatures. Aucun APK n'est publié.
- La CI PostgreSQL utilise une stack Supabase locale jetable ; aucune migration de production n'est déclenchée.
- La CI Deno type-check les 19 points d'entrée.
- Un workflow navigateur dédié exécute la recette admin simulée.
- Aucun dossier `androidTest` / scénario d'instrumentation Android n'est présent dans le dépôt ; aucune recette sur téléphones physiques n'a été exécutée.
- Le parcours navigateur n'utilise pas de véritable Supabase Auth/MFA/AAL2 ; ces scénarios restent à valider sur un environnement temporaire réel.
- Au dernier contrôle, Android et PostgreSQL n'avaient pas rendu de verdict final. Les tests pgTAP et le lint SQL ne sont donc pas considérés comme réussis.

## Décisions de sécurité maintenues

Aucun déploiement Vercel, aucune publication APK, aucune migration Supabase distante/production, aucun changement de données de production et aucun appel IA fournisseur n'ont été effectués. Les APK CI utilisent une signature temporaire et ne sont pas publiés.

## Conclusion

**Prompt 00 : JAUNE / validation partielle.** Les contrats Python, le typage Deno et la recette UI admin simulée sont verts. La clôture du socle reste conditionnée par le résultat final du build Android et par le replay complet PostgreSQL 17 avec pgTAP et lint. Les recettes Supabase Auth/MFA réelles et Android sur appareils physiques restent hors de la preuve actuelle.


## Addendum — résultat consolidé au dernier contrôle du 8 novembre 2026

- [PostgreSQL 17 run 42490187970](https://github.com/KioskoERP/Kiosko/actions/runs/42490187970) : **PASS intégral**, y compris replay complet, deuxième `db reset`, pgTAP (`All tests successful`) et `db lint --level error`.
- [Deno run 42489800141](https://github.com/KioskoERP/Kiosko/actions/runs/42489800141) : **PASS**, les 19 fonctions typées.
- [Playwright admin run 42489868405](https://github.com/KioskoERP/Kiosko/actions/runs/42489868405) : **PASS**, backend simulé.
- [Android run 42489800194](https://github.com/KioskoERP/Kiosko/actions/runs/42489800194) : 77 tests exécutés, 1 échec dû à un test qui compare des horodatages fournisseurs différents tout en exigeant la même identité.
- Correction du scénario JUnit dans `KioskoSmsEventIdentityTest.kt`, même horodatage fournisseur et IDs appareil/inbox distincts ; commit `74fa4754c68f8d5b65374ccc05b236ceb2e0d70f`.
- [Android run 42490651655](https://github.com/KioskoERP/Kiosko/actions/runs/42490651655) : en cours au dernier contrôle ; aucun PASS de compilation/JUnit/signature n'est revendiqué.

**Conclusion mise à jour : JAUNE.** PostgreSQL, contrats Python, Deno et admin browser E2E sont verts. Android reste à confirmer. La recette Android physique 4–5 téléphones/200 SMS/72 h et l'authentification réelle Supabase ne sont pas couvertes par ces runs.
