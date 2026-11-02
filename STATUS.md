# Kiosko — Statut d'exécution

Mise à jour : 2 novembre 2026. Dépôt cible : `KioskoERP/Kiosko`, branche `main`.

## Synthèse

| Prompt | Livrable | État code/local | Réserve d'intégration |
|---|---|---|---|
| 0.1 | Cadrage technique | Terminé/documenté | Build Gradle à confirmer |
| 0.2 | Schéma commun | Terminé, 15/15 tests locaux consignés | Migration et contrat PostgreSQL à exécuter en test |
| 0.3 | Sécurité/RLS | Terminé, 15/15 modèle et 19/19 contrôles statiques consignés | Scénarios SQL à exécuter en PostgreSQL |
| 0.4 | Provisionnement/Auth | Livrables intégrés, modèle local testé | Auth réelle, Edge/Deno et intégration Android |
| 0.5 | Offline-first/sync | Livrables intégrés, moteur de référence testé | PostgreSQL, WorkManager runtime et sept repositories |
| 0.6 | Notifications | Livrables intégrés, contrats locaux testés | FCM et appareil réel |
| 0.7 | WhatsApp/briefings | Livrables intégrés, tests locaux exécutés | Android/WorkManager et sources métier |
| 0.8 | Abonnements/paiements | Moteur local et contrat SQL préparés | Recette PostgreSQL + intégrations réelles |
| 0.9 | Thèmes/langues/design | Design system et ressources livrés | Build Android/appareil ; Poppins provisionnée et vérifiée au build |
| 0.10 | Console admin | PWA FR/EN, MFA TOTP/AAL2, six KPI, clients/paiements/réglages | Auth/AAL2 réel + PostgreSQL |
| 0.11 | Sécurité APK/exports | R8, attestation certifiée au démarrage et en sync, PDF/XLSX | Build Android, keystore réel, appareils |
| 0.12 | IA locale | Prévisions, anomalies, score, coach, Q/R hors ligne et voix FR/EN, UI raccordée au shell | Données métier des sept apps non encore branchées ; API externe facultative |
| 0.13 | Distribution | Générateur/site FR/EN, sept fiches et guides | APK signés/URL réelles avant publication |

## Preuves locales réexécutées

- `python -m unittest discover -s local-schema/tests -q` : **193/193 PASS**.
- Contrat JVM pur IA/version/signature/XLSX : **PASS**.
- Transpilation syntaxique TypeScript : 19 fichiers, **0 erreur** (pas un type-check Deno).
- Compilation syntaxique Python : 20 fichiers, **PASS**.
- Analyse XML Android dans l'arbre fusionné : 25 fichiers, **PASS**.
- `node --check` : 2 fichiers, **PASS**.
- `bash -n` : 2 scripts, **PASS**.
- Générateur de distribution : **7/7** fiches et logos ; APK non publiés tant qu'ils ne sont pas signés.
- Parcours Chromium simulé : **PASS** avec client Supabase factice (connexion, TOTP/AAL2 simulé, six KPI, paiements, clients, réglages/catalogues).
- Test statique ajouté : l'assistant hors ligne est affiché dans le shell partagé utilisé par les sept `MainActivity`; les valeurs vides sont déclarées indisponibles plutôt que simulées.

Commande reproductible : `scripts/verify-prompts-0.10-0.13.sh`.

## État d'intégration

**JAUNE au niveau intégration globale.** Aucun build des sept APK, test Android réel, type-check/runtime Deno, recette PostgreSQL 17 ou vérification Supabase Auth/AAL2 réelle n'a été exécuté dans ce workspace. La navigation Chromium vers localhost est bloquée par l'environnement ; le banc en mémoire ne remplace pas une recette réseau. Le contrôle de signature au démarrage transmet maintenant l'empreinte issue de `PackageManager`, et l'Edge Function vérifie version installée, clé active et certificat enregistré avant de délivrer la politique d'update ; ce chemin reste à tester contre PostgreSQL/Supabase réel.

Poppins est provisionnée via `fetchPrompt09Poppins`, avec contrôle du Git blob SHA amont, avant `preBuild`. Son inclusion effective dans un APK reste à confirmer par Gradle/Android SDK.

## État distant et restrictions

L'intégration GitHub `main` est basée sur le HEAD de départ `e97ce539b434728556afebe567623edfe5185628`; le commit résultant figure dans l'historique de `main`. Aucune CI, aucun déploiement Vercel, aucune publication APK et aucune mutation Supabase de production n'ont été déclenchés. La recette PostgreSQL sur branche Supabase temporaire attend l'accord explicite sur le coût horaire indiqué dans la passation.
