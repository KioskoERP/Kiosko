# Kiosko — Document de continuité

Dernière mise à jour : 2026-11-01

## Règle permanente prioritaire
Avant chaque réponse, décision ou action liée au projet, consulter les prompts et cahiers pertinents dans le dépôt et s’y conformer strictement. Après chaque réponse/action de projet, mettre à jour CONTINUITY.md, README.md et STATUS.md sur main. Ne jamais prétendre qu’une lecture, action ou mise à jour a réussi sans vérification.

## Dépôt et contraintes
- Dépôt privé : https://github.com/KioskoERP/Kiosko
- Branche autorisée : main uniquement.
- Pas de branche, PR, CI, migration appliquée, déploiement ni frais sans accord explicite écrit.

## Sources
- Archive conversation : Prompts_version_texte_TXT.zip, prompts 00 à 07 en texte.
- Archive conversation : Les cahiers de charge.zip, cahiers 01 à 07.
- Les PDF versionnés dans le dépôt restent les sources canoniques.

## État vérifié au 2026-11-01
- Prompt 0.1 lu dans son intégralité depuis Prompts_00_Socle_commun.txt.
- Prompt 0.1 demande : comparaison Android natif/Flutter/Capacitor, choix motivé en 10 lignes; comparaison monorepo/dépôts séparés; conventions; identifiants des 7 apps; bibliothèques gratuites et licences; document de décisions et questions; aucun code; attendre accord écrit avant Prompt 0.2.
- Une proposition préliminaire a été communiquée, mais elle n’est PAS considérée comme livrable final/validé : domaine officiel manquant; bibliothèques et conventions à vérifier; aucune validation écrite du porteur.
- Aucun code applicatif écrit dans le cadre de Prompt 0.1.
- Les mises à jour documentaires tentées précédemment n’ont pas été confirmées; ne pas les considérer comme accomplies.

## Reprise obligatoire
1. Reprendre le Prompt 0.1 exactement selon son canevas et finaliser le document de décisions, en signalant les éléments à confirmer.
2. Poser une seule question à la fois lorsqu’une information est bloquante.
3. Ne passer au Prompt 0.2 qu’après accord explicite écrit du porteur.
4. Après chaque réponse/action de projet, actualiser les trois documents sur main et vérifier les commits.

## Fichier de passation — Socle commun — Prompt 0.1 — 2026-11-01
1. Fait : prompt 0.1 relu; cadrage préliminaire partagé.
2. Fichiers créés/modifiés : aucun fichier applicatif; mise à jour documentaire non confirmée.
3. Tables/fonctions/écrans : aucun.
4. Décisions proposées, non validées : Android natif Kotlin; monorepo avec noyau commun et 7 apps.
5. Points ouverts : domaine officiel; validation de la pile, conventions et bibliothèques/licences; accord du porteur.
6. Prochain prompt : 0.2 — Schéma de données commun, après validation explicite de 0.1.
7. Accord explicite requis : code après 0.1, CI, PR, migrations appliquées, déploiement, dépenses.

Étape non terminée. Attendre les réponses et l’accord du porteur avant de passer à la suivante.


## Prompt 0.1 — proposition consolidée, 2026-11-01 (non approuvée)
- Domaine de référence fourni par le porteur : kiosko-d3c.pages.dev. Proposition d’identifiants : dev.pages.kioskod3c.kiosko, dev.pages.kioskod3c.bootik, dev.pages.kioskod3c.zipple, dev.pages.kioskod3c.naxa_services, dev.pages.kioskod3c.cotiz, dev.pages.kioskod3c.loyable, dev.pages.kioskod3c.naxa_hotel. Normalisation du tiret en supprimant le tiret dans le segment; convention à confirmer. Les applicationId sont coûteux à changer après publication.
- Architecture recommandée : Android natif Kotlin, monorepo avec modules partagés et 7 modules d’app; recommandations provisoires, pas approuvées.
- Comparaison de pile : Kotlin natif offre le contrôle le plus direct du cycle de vie Android, WorkManager, SQLite/Room et réception SMS; Flutter peut fournir une UI partagée mais la réception SMS/background dépend de plugins natifs; Capacitor dépend également de plugins et du pont JS. Pour la fiabilité SMS sur appareils modestes, recommandation Kotlin natif. Aucun choix validé.
- Structure : monorepo recommandé pour mutualiser synchronisation, sécurité, composants et conventions; dépôts séparés offrent indépendance mais multiplient les divergences et la maintenance.
- Conventions proposées : modules/features par domaine; chaînes externalisées FR/EN; design tokens par marque; erreurs typées et messages localisés; logs sans données personnelles/SMS/OTP; versionnage central et table app_versions à définir au Prompt 0.2.
- Bibliothèques à évaluer, gratuites/open source, sous réserve de vérification des versions/licences au moment d’implémenter : ML Kit Barcode Scanning (propriétaire Google, conditions Google; pas une licence OSS classique), Tesseract OCR (Apache-2.0), Android SpeechRecognizer (API Android, dépendance au service disponible; pas bibliothèque tierce), Android PdfDocument (API Android), MPAndroidChart (Apache-2.0; vérifier maintenance/compatibilité). Aucun ajout ni engagement de licence effectué.
- Questions restantes : confirmer convention finale des applicationId; confirmer Kotlin/monorepo; confirmer approche OCR/voix/PDF/graphes et accepter les conditions de ML Kit si retenu; accord écrit avant Prompt 0.2.
- Aucun code écrit. Pas de migration, CI, branche, PR, déploiement ni dépense.


## Passage au Prompt 0.2 — accord reçu, 2026-11-01
- Le porteur a explicitement validé le document de décisions du Prompt 0.1 dans la conversation.
- Prompt 0.2 est démarré : schéma PostgreSQL commun sous forme de migrations ordonnées non appliquées, description SQLite sync_queue et dictionnaire de données.
- Aucun SQL n'a encore été créé ni testé dans cette action. Avant de concevoir le schéma détaillé, vérifier les cahiers des charges pertinents et l'état réel du dépôt.
- Contraintes inchangées : main uniquement; aucune CI, migration appliquée, déploiement, dépense ni branche/PR sans accord distinct.
