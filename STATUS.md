# Kiosko — Statut du projet

Dernière mise à jour : 2026-11-01

## Phase actuelle
**Prompt 0.1 — Cadrage technique et structure : en cours, non terminé, non approuvé.**

## Vérifié
- Archive Prompts_version_texte_TXT.zip présente dans la conversation; Prompts_00_Socle_commun.txt extrait et Prompt 0.1 lu intégralement.
- Prompt 0.1 exige une comparaison de piles en 10 lignes, comparaison monorepo/dépôts séparés, conventions, identifiants des sept apps, bibliothèques gratuites avec licences, document de décisions et questions.
- Il interdit tout code pour cette étape et exige l’accord écrit du porteur avant Prompt 0.2.
- Aucun code applicatif écrit pour Prompt 0.1.

## Proposition préliminaire communiquée — non validée
- Android natif Kotlin est la recommandation provisoire.
- Monorepo avec noyau commun et sept applications est la recommandation provisoire.
- Les conventions et bibliothèques citées précédemment restent à confirmer et vérifier; elles ne sont pas déclarées retenues.

## Bloquant
Le domaine officiel nécessaire pour proposer les identifiants Android n’a pas été fourni. Le porteur n’a pas encore validé par écrit le document de décisions complet.

## Prochaine étape
Finaliser Prompt 0.1 dans son canevas exact, résoudre les questions ouvertes une par une et attendre l’accord explicite. Ne pas commencer Prompt 0.2 avant cet accord.

## Contraintes permanentes
- main uniquement; pas de branche ni PR.
- aucune CI, migration appliquée, déploiement ou dépense sans autorisation explicite.
- Après chaque réponse/action projet, mettre à jour README.md, STATUS.md et CONTINUITY.md sur main.


## Mise à jour — Prompt 0.1 consolidé, 2026-11-01
- Domaine reçu : kiosko-d3c.pages.dev.
- Identifiants Android proposés (non confirmés) : dev.pages.kioskod3c.kiosko, dev.pages.kioskod3c.bootik, dev.pages.kioskod3c.zipple, dev.pages.kioskod3c.naxa_services, dev.pages.kioskod3c.cotiz, dev.pages.kioskod3c.loyable, dev.pages.kioskod3c.naxa_hotel.
- Recommandations non approuvées : Kotlin natif; monorepo avec modules communs + sept apps.
- Comparatif synthétique : Kotlin contrôle directement APIs Android, WorkManager, Room et SMS; Flutter/Capacitor exigent des plugins natifs pour les tâches SMS/background et ajoutent une couche d’intégration. Monorepo facilite la cohérence et le partage; dépôts séparés isolent les cycles mais augmentent duplication/maintenance.
- Conventions proposées : architecture par fonctionnalités; ressources de chaînes FR/EN sans texte UI codé en dur; design tokens par marque; erreurs typées/localisées; logs sans données sensibles; version centralisée et table app_versions à définir en 0.2.
- Bibliothèques candidates, non intégrées : ML Kit Barcode Scanning (conditions Google, non OSS classique), Tesseract OCR (Apache-2.0), Android SpeechRecognizer (API système), Android PdfDocument (API système), MPAndroidChart (Apache-2.0; vérifier maintenance). Licences/versions à revalider avant implémentation.
- Questions ouvertes : confirmer les applicationId proposés et les recommandations techniques; décider des bibliothèques; accord explicite requis pour démarrer 0.2.
- Aucun code ni migration appliquée; aucune CI/branche/PR/déploiement/dépense.


## Mise à jour — 2026-11-01
- **Prompt 0.1 : validé explicitement par le porteur** dans la conversation.
- **Prompt 0.2 : démarré**, objectif : migrations PostgreSQL ordonnées non appliquées, description de SQLite `sync_queue`, dictionnaire de données.
- Aucun fichier SQL créé/testé dans cette mise à jour documentaire. Le schéma détaillé reste à élaborer après inspection des cahiers et de l'état du dépôt.
- Pas de CI, migration appliquée, déploiement, branche, PR ni dépense.
