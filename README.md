# Kiosko

Famille de sept applications Android partageant un socle commun et un backend Supabase.

## Source de vérité et méthode
Les prompts et cahiers des charges pertinents du dépôt sont prioritaires. Toute IA/intervenant doit les consulter avant chaque réponse, décision ou action liée au projet et suivre leur canevas sans improvisation. Après chaque action/réponse projet, mettre à jour README.md, STATUS.md et CONTINUITY.md sur main.

## État
Prompt 0.1 (cadrage technique et structure) est en cours, non terminé et non approuvé. Aucune code applicatif n’a été écrit pour cette étape. Voir STATUS.md et CONTINUITY.md.

## Contraintes
- main uniquement; aucune branche ni PR.
- Pas de CI, migration appliquée, déploiement ou dépense sans accord explicite écrit.
- Ne pas passer au Prompt 0.2 avant validation explicite du document de décisions du Prompt 0.1.


## Prompt 0.1 — proposition consolidée (2026-11-01, non approuvée)
- Domaine fourni : kiosko-d3c.pages.dev. ApplicationId proposés : dev.pages.kioskod3c.kiosko / bootik / zipple / naxa_services / cotiz / loyable / naxa_hotel (segments normalisés; à confirmer avant publication).
- Recommandation provisoire : Android natif Kotlin; monorepo avec socle partagé et sept apps. Voir STATUS.md et CONTINUITY.md pour comparatifs et points ouverts.
- Bibliothèques envisagées seulement : ML Kit Barcode (conditions Google, non OSS classique), Tesseract OCR (Apache-2.0), API Android SpeechRecognizer, Android PdfDocument, MPAndroidChart (Apache-2.0; vérifier maintenance/compatibilité). Pas encore retenues ni intégrées.
- Prompt 0.1 reste non approuvé; aucun code. Attendre l’accord explicite avant Prompt 0.2.


## Avancement
Le porteur a validé Prompt 0.1. Prompt 0.2 (schéma commun) est démarré; migrations prévues non appliquées. Aucun schéma ni code n'est déclaré livré tant que les fichiers et contrôles ne sont pas vérifiés.
