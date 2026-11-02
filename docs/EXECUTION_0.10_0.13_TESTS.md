# Résultats des contrôles locaux — Prompts 0.10 à 0.13

**Date :** 2 novembre 2026  
**Portée :** arbre fusionné 0.4–0.13, construit à partir du HEAD GitHub `e97ce539b434728556afebe567623edfe5185628`.  
**Exécution :** locale uniquement. Aucune CI, migration Supabase distante, publication, ni mise en ligne.

## Contrôles exécutés

| Contrôle | Résultat vérifié |
|---|---:|
| `python -m unittest discover -s local-schema/tests -q` | **193/193 PASS** |
| Contrat JVM pur IA / version / signature / XLSX, avec rejet NaN/Infinity | **PASS** |
| `node --check admin-web/src/admin.js` | **PASS** |
| `node --check distribution/site/site.js` | **PASS** |
| Transpilation syntaxique TypeScript des Edge Functions | **19 fichiers, 0 erreur** ; aucun type-check Deno |
| Compilation syntaxique Python | **20 fichiers PASS** |
| Analyse XML Android sur l'arbre fusionné | **4 fichiers du patch PASS** (21 XML historiques de `main` conservés inchangés) |
| `bash -n` build APK et fingerprint | **2 scripts PASS** |
| Générateur de la page de téléchargement | **7/7 applications et logos présents** |
| Parcours Chromium simulé de la console admin | **PASS** : connexion, TOTP/AAL2 simulé, 6 KPI, paiement, client, réglages/catalogues |
| Contrat statique d'attestation au démarrage | **PASS** : PackageManager → certificat/device hash → Edge Function → clé active + certificat de version ; incident journalisé avant refus |
| Contrat statique d'intégration assistant | **PASS** : `LocalAssistantScreen` appelé depuis `ProductAppRoot`, utilisé par les sept activités ; données absentes affichées comme non disponibles |

Commande reproductible : `scripts/verify-prompts-0.10-0.13.sh`. Elle lance aussi `scripts/test-admin-web-mock.py` si Playwright et Chromium sont disponibles.

Les contrats JVM et Python emploient des données fictives. La simulation navigateur utilise un faux client Supabase ; elle ne valide pas le réseau, Supabase Auth ni le TOTP réel. La vérification d'empreinte au démarrage utilise la valeur calculée par Android `PackageManager`, mais le endpoint distant n'a pas été exécuté sur Supabase.

## Contrôles non exécutés ou bloqués

| Contrôle | Statut | Motif |
|---|---|---|
| PWA via origine HTTP/HTTPS réelle + Supabase Auth/MFA | **NON EXÉCUTÉ** | Chromium est bloqué pour la navigation vers localhost ; aucun AAL2 réel sur environnement temporaire |
| Migrations 0.2–0.11 sur PostgreSQL 17 jetable | **NON EXÉCUTÉ** | `psql`, Docker et serveur PostgreSQL indisponibles ; branche Supabase facturée 0,01344 USD/heure en attente d'accord sur ce coût |
| Build Android des 7 APK, Compose, Room/KAPT, manifest merge, R8 | **NON EXÉCUTÉ** | Gradle/Wrapper et Android SDK indisponibles |
| APK signés réels, APK altéré/re-signé sur appareil | **NON EXÉCUTÉ** | Aucun keystore de production, `apksigner`, appareil ou ADB disponible |
| PDF Android et partage WhatsApp réel | **NON EXÉCUTÉ** | Android SDK/appareil indisponible ; le contrat XLSX pur JVM a été exécuté |
| Type-check/runtime Edge Functions Deno | **NON EXÉCUTÉ** | Deno indisponible ; seule la transpilation TypeScript syntaxique a été faite |
| IA alimentée par les données métier réelles des 7 apps | **NON EXÉCUTÉ** | Les sources métier restent placeholders ; l'interface commune est raccordée mais reçoit une map vide et annonce les valeurs absentes |
| IA distante | **NON CONFIGURÉE** | Aucun endpoint/modèle/secret fournisseur ; le moteur local reste disponible |

## Verdict

Les livrables 0.10–0.13 et les contrôles locaux exécutables sont intégrés ; **les quatre prompts restent jaunes au niveau intégration**. Il manque les recettes PostgreSQL, Android/appareil, Deno/Edge, Auth/MFA réelle et les métriques métier connectées. La simulation Chromium n'est pas une preuve d'authentification. Aucun hash APK, certificat ou lien de téléchargement réel n'est fabriqué.

Le HEAD de départ vérifié sur GitHub `main` est `e97ce539b434728556afebe567623edfe5185628`. Le commit d'intégration contient ce rapport et les livrables 0.4–0.13.
