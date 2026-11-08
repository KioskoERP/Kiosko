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


## Recettes complémentaires exécutées — contrôle du 8 novembre 2026, HEAD f085a5561a6d5874dabbf9446161c2385168b5a1

### Résultats CI associés au HEAD courant

- [PostgreSQL 17 run 42496606467](https://github.com/KioskoERP/Kiosko/actions/runs/42496606467) : **PASS**. 271 tests Python (unittest), stack PostgreSQL 17 jetable, rejeu des migrations, contrats pgTAP (All tests successful) et lint SQL niveau error.
- [Deno Edge Functions run 42496606382](https://github.com/KioskoERP/Kiosko/actions/runs/42496606382) : **PASS**, typage des 19 points d'entrée.
- [Admin navigateur run 42496606305](https://github.com/KioskoERP/Kiosko/actions/runs/42496606305) : **PASS**, parcours Playwright Chromium avec backend simulé.
- [Android run 42490651655](https://github.com/KioskoERP/Kiosko/actions/runs/42490651655) : **PASS** sur le commit source 74fa4754c68f8d5b65374ccc05b236ceb2e0d70f : BUILD SUCCESSFUL, 7 APK debug + 7 APK release minifiées, signatures vérifiées par apksigner, suite JVM du module partagé exécutée. Le diff de ce commit vers le HEAD courant ne contient aucun changement Android/Kotlin ; il ne comprend que documentation/statut et commentaires de workflow. Une relance stricte sur le HEAD courant, [run 42496606542](https://github.com/KioskoERP/Kiosko/actions/runs/42496606542), était encore marquée en cours au moment de cette mise à jour : le PASS de référence est donc une preuve source-équivalente, pas le verdict de cette relance.

### Recette comptable et multi-services — résultat de l'audit code + tests

- Les tests JVM du moteur Orange Money couvrent dépôt (OM diminué, cash augmenté, commission explicite), retrait, transfert commercial sans commission, transfert de commission, rejet des historiques/statuts non confirmés, doublons et soldes négatifs.
- Les tests JVM du moteur multi-services couvrent les floats par réseau, achat/vente de stocks de crédit, compte ENEO/CANAL+, paiement marchand MTN et transferts inter-réseaux.
- **Limite bloquante constatée dans le flux applicatif :** KioskoSmsAccountingRepository appelle le moteur KioskoAccountingEngine pour le flux Orange Money uniquement ; il n'appelle pas KioskoMultiServiceAccountingEngine. Le SMS MTN marchand reconnu est conservé en revue avec MTN_FLOAT_LEDGER_NOT_YET_IMPLEMENTED. Les autres familles de services sont conservées en revue (ou marquées LOCAL_RULE_NOT_CONNECTED_TO_ACCOUNTING) et ne postent pas dans leurs comptes. Les tests du moteur multi-services prouvent des règles isolées, pas leur intégration Room/outbox.
- Les entités Room vérifiées couvrent paramétrage, solde d'ouverture, transactions SMS et écritures ledger. Aucun modèle de clôture journalière, période comptable, ajustement manuel/tardif ou report mensuel n'est présent dans ces entités. La recette clôture + ajustement tardif **échoue au contrôle de couverture** : fonctionnalités à implémenter avant un test de bout en bout.

### Recette hiérarchie parent/enfant

- Le schéma distant public.outlets a été inspecté en lecture seule : aucun champ parent, niveau hiérarchique, profondeur ou lien d'ascendance.
- Aucun nom de colonne/table correspondant à parent/hierarchy/ancestor/root n'a été trouvé dans le schéma public distant.
- Les tests Prompt 0.3 couvrent l'isolation organisation/point de vente et les rôles ; ils ne démontrent pas les règles parent → enfant, les profondeurs 1–3, les restrictions de modification SIM enfant ni les alertes consolidées.
- Verdict de cette recette : **NON COUVERTE / modèle hiérarchique à implémenter**, et non PASS.

### Recette Supabase et intégrations externes — précontrôle distant en lecture seule

Projet fbdunsplvopdekniyfhx (PostgreSQL 17.11, région eu-west-3) : 23 migrations connues jusqu'à 20261107180000, 55 tables publiques inspectées, RLS activé sur chacune. Le déploiement Edge distant contient **10 fonctions sur les 19 présentes dans le dépôt** ; les 9 absentes comprennent notamment sync-batch et kiosko-sms-recovery. Le client Android de récupération multi-appareil appelle précisément kiosko-sms-recovery : le parcours distant ne peut pas être validé tant que cette fonction n'est pas déployée et testée.

Les Advisors distants signalent 9 fonctions SECURITY DEFINER exécutables par authenticated (leurs corps inspectés vérifient actuellement l'acteur, le rôle et, via private.current_user_record_id, une session/appareil actif ; avertissement à auditer, pas vulnérabilité démontrée), 29 tables RLS sans policy (accès par défaut refusé), un doublon d'index en WARN, ainsi que 90 FK sans index couvrant et 52 index inutilisés en INFO. Aucune correction n'a été appliquée à la base distante.

L'E2E admin est simulé et n'est pas une preuve de Supabase Auth/MFA réelle. Aucun compte de recette distant n'a été créé. Aucun appel Gemini, Groq, OpenRouter, opérateur télécom, paiement ou API externe n'a été lancé ; aucune clé fournisseur n'a été utilisée.

### Recette appareils physiques et sécurité opérationnelle

Aucun dossier androidTest/instrumentation n'existe dans le dépôt et aucun téléphone physique/ADB n'était disponible dans cette exécution. Les scénarios permission SMS réelle, import d'une boîte de réception réelle, réception en veille, batterie/économie d'énergie, double SIM, mode avion/offline, redémarrage et transfert entre téléphones ne sont donc **pas exécutés**. Le test Playwright et les tests JVM ne remplacent pas cette recette.

### Verdict consolidé

**CI automatisée : VERTE** pour les contrôles DB/Python, Deno, Admin simulé et build/test/signature Android sur source équivalente. **Recette métier intégrée et validations terrain : JAUNES / NON CERTIFIÉES** pour les raisons listées ci-dessus. Aucun déploiement, aucune publication APK, aucune migration distante, aucune écriture de données distante et aucun appel IA fournisseur n'ont été effectués.
