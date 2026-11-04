# Audit technique — session sécurisée et fonctionnement hors connexion

Date : 4 novembre 2026  
Dépôt : `KioskoERP/Kiosko`  
Branche de référence : `main`  
HEAD audité : `ac5d90f4cd128cc68c8c3b51c15ecb1aa942fa77`

## Conclusion

Les exigences fonctionnelles des sections 12–13 de l'additif sont documentées et validées. Le dépôt contient déjà plusieurs briques techniques réutilisables, mais **le parcours d'authentification, le verrouillage après inactivité et l'accès hors connexion ne sont pas encore opérationnels de bout en bout dans l'application Kiosko**.

Il serait incorrect de déclarer cette fonctionnalité terminée sur la seule présence de classes PIN, biométrie ou synchronisation.

## Éléments présents dans le code

| Élément | Preuve dans `main` | Limite constatée |
|---|---|---|
| PIN local | `LocalUnlockPinVault.kt` | PIN limité à 4 chiffres ; vérification HMAC avec clé Android Keystore ; sel et vérificateur conservés dans SharedPreferences ; aucun compteur de tentatives ni temporisation progressive visible |
| Biométrie | `LocalBiometricUnlock.kt` | Utilitaire BiometricPrompt autonome ; aucun raccordement au parcours principal Kiosko constaté |
| Comptes locaux | `LocalAccountSwitcher.kt` | Roster local et changement par PIN ; le commentaire précise que la couche Auth doit fournir le jeton du compte sélectionné |
| File hors ligne | `SyncDatabase.kt`, `SyncEntities.kt` | Room conserve une file durable ; `OfflineWriteRepository.write` écrit l'enregistrement et l'opération d'outbox dans une même transaction |
| Synchronisation | `OfflineSyncWorker.kt` | WorkManager, reprises et lots idempotents présents ; le moteur exige un `AccessTokenProvider` et un contexte compte/organisation/point de vente/appareil |
| Initialisation sync | `KioskoOfflineBootstrap.kt` | Fournit le point d'initialisation, mais aucun appel n'est visible dans `MainActivity` Kiosko ou `ProductAppRoot` |
| Protection des payloads | `SyncPayloadSafety.kt` | Refuse notamment PIN, OTP, mots de passe, jetons et corps SMS bruts dans les payloads de synchronisation |
| Horloge hors ligne | `OfflineClockGuard.kt`, `OfflineAccessPolicy.kt` | Détecte certains retours d'horloge et applique une grâce d'abonnement de 7/14 jours ; ce n'est pas un verrouillage de session après inactivité |

## Écarts bloquants

### 1. Authentification Android non raccordée

- `supabase/functions/managed-login/index.ts` existe et authentifie par téléphone/mot de passe.
- Cette fonction exige déjà `organization_id` et `outlet_id` dans la requête avant l'appel à `signInWithPassword`.
- L'additif décrit, lui, un parcours où l'utilisateur se connecte puis sélectionne un point de vente. Le contrat actuel ne permet donc pas encore ce parcours sans adaptation (par exemple séparer l'authentification de l'enregistrement de l'appareil ou fournir un mécanisme sécurisé de découverte des points de vente).
- Le point d'entrée Android `MainActivity` appelle uniquement `ProductAppRoot`. Dans le shell inspecté, aucun écran de connexion, appel à `managed-login`, stockage sécurisé des jetons ou fournisseur concret de jeton n'est raccordé.

### 2. Verrouillage de session non implémenté dans le parcours

- Aucun gestionnaire d'inactivité, observateur du cycle de vie, écran de verrouillage ni préférence de délai n'a été trouvé dans le flux `MainActivity → ProductAppRoot`.
- Les règles approuvées ne sont donc pas appliquées par l'interface : 30 minutes par défaut, choix 1/5/10/15/30/60 minutes ou verrouillage à chaque sortie, avertissement deux minutes avant et préservation des brouillons.
- L'absence de l'option « Rester connecté » n'est pas encore une preuve de conformité : le shell inspecté ne possède pas encore de véritable parcours de session utilisateur.

### 3. Chiffrement des données locales à traiter avant activation

- `KioskoOfflineDatabaseFactory` utilise `Room.databaseBuilder(...)` sans factory SQLCipher ni autre couche de chiffrement applicatif visible.
- Aucune dépendance SQLCipher ou équivalent n'est déclarée dans `core/shared/build.gradle.kts`.
- Le manifeste Kiosko désactive la sauvegarde Android, ce qui est utile mais ne remplace pas le chiffrement de la base locale exigé par l'additif.
- Le PIN et le chiffrement des données Room sont deux sujets distincts : le coffre PIN actuel ne chiffre pas la base métier.

### 4. Synchronisation existante mais pas encore activée dans le shell Kiosko

- `KioskoOfflineBootstrap.install` ouvre Room, installe le runner réseau et programme la reprise WorkManager.
- `OfflineSyncWorker` exige un jeton utilisateur valide ; sans intégration Auth/jetons et sans initialisation depuis le contexte compte/point de vente/appareil, la présence du worker ne prouve pas que Kiosko synchronise réellement ses opérations hors connexion.
- Le comportement à la révocation distante doit rester celui de l'additif : accès local limité aux données déjà autorisées, aucune action exigeant une validation serveur actuelle avant reconnexion.

## Décisions métier retenues

- Pas d'option « Rester connecté ».
- Verrouillage après inactivité : 30 minutes par défaut, configurable selon les valeurs documentées dans l'additif.
- Le compteur et le verrouillage continuent de fonctionner sans Internet.
- Le déverrouillage local hors ligne est autorisé par un mécanisme protégé ; l'authentification locale ne peut pas prouver qu'une révocation distante n'a pas eu lieu.
- Les actions serveur protégées sont suspendues jusqu'à validation en ligne.
- Les brouillons et opérations en attente sont préservés ; la synchronisation au retour du réseau utilise les identifiants idempotents existants.

## Séquence technique recommandée

1. Définir et tester le contrat d'authentification : connexion téléphone/mot de passe, découverte/sélection des points de vente autorisés, puis rattachement du terminal.
2. Ajouter un stockage de session protégé par Android Keystore et un `AccessTokenProvider` concret, avec renouvellement/expiration et déconnexion.
3. Mettre en place le chiffrement de la base locale et une stratégie de migration des bases déjà créées, sans perte de la file d'attente.
4. Intégrer le coffre PIN et la biométrie au parcours Auth ; ajouter limitation des tentatives et récupération exigeant une authentification en ligne.
5. Implémenter le gestionnaire d'inactivité, les paramètres, l'avertissement et l'écran de verrouillage dans le shell partagé.
6. Initialiser la synchronisation seulement après établissement du compte, du point de vente et du terminal.
7. Tester fermeture/réouverture, redémarrage, perte réseau, reprise, changement d'heure, expiration de jeton, révocation, changement de compte et absence de doublons sur les APK concernés.

## État CI à la révision auditée

Les trois workflows complets ont réussi sur le commit `0b8edd5a1d346a0a4df65cdeb8e3e7d09aa4c284` :
- Android sept applications : run [41631473853](https://github.com/KioskoERP/Kiosko/actions/runs/41631473853).
- Deno, 17 entrypoints : run [41631473855](https://github.com/KioskoERP/Kiosko/actions/runs/41631473855).
- PostgreSQL 17, migrations, pgTAP et lint : run [41631473906](https://github.com/KioskoERP/Kiosko/actions/runs/41631473906).

Ces runs précèdent les commits de garde-fou anti-doublon SMS intégrés ensuite dans `main`. Aucun run GitHub Actions n'est associé au HEAD `ac5d90f` au moment de l'audit ; les contrôles observés sur ce HEAD sont le statut Vercel et le check Supabase Preview, tous deux réussis. Les succès du commit `0b8edd5` ne valident donc ni les modifications anti-doublon postérieures ni la session hors connexion.

## Statut

**Spécification : validée.**  
**Briques techniques : partiellement présentes.**  
**Intégration Android/Auth/session : non livrée.**  
**Chiffrement applicatif de la base locale : non démontré.**  
**Recette sur appareils réels : non effectuée.**  
**Statut de la fonctionnalité : OUVERT — ne pas déclarer vert.**

Aucun code applicatif, aucune migration Supabase distante, aucun APK de production et aucun déploiement n'ont été modifiés ou effectués pendant cet audit documentaire.

## Réévaluation partielle après intégration — 4 novembre 2026

La conclusion ci-dessus correspond au HEAD ancien `ac5d90f4cd128cc68c8c3b51c15ecb1aa942fa77` et ne doit pas être lue comme l'état de toutes les révisions ultérieures. Depuis cet audit, le parcours Auth/session a été ajouté au shell Kiosko et le support de base locale chiffrée a été introduit dans le code commun. Cette note porte uniquement sur le correctif du compteur d'inactivité ; elle ne certifie pas les autres composants.

Sur le HEAD `50e0873098206642541044eb9e97229fd8be831a` :
- La politique persistée emploie désormais `SystemClock.elapsedRealtime()`, pas `System.currentTimeMillis()`, pour mesurer l'inactivité.
- Le compteur `Settings.Global.BOOT_COUNT` est enregistré avec l'activité. Un compteur différent, manquant, un horodatage ancien ou une valeur monotone ayant reculé invalide la fenêtre et impose le verrouillage.
- Le gate vérifie le marqueur chaque seconde ; l'avertissement utilise la même base monotone.
- Quatre tests JVM sont présents pour les cas nominal, redémarrage, retour de compteur et métadonnées de démarrage indisponibles.

**Non vérifié :** aucun test Gradle/JUnit ni build Android n'a été exécuté sur ce HEAD. La présence des tests ne vaut pas leur exécution. La fonctionnalité session reste ouverte jusqu'à la validation Gradle et la recette sur appareils réels, notamment la disponibilité de `BOOT_COUNT` sur les modèles ciblés.

## Mise à jour après l'audit initial — 5 novembre 2026

Les écarts décrits plus haut correspondent au HEAD de l'audit initial `ac5d90f4cd128cc68c8c3b51c15ecb1aa942fa77`. Ils ne décrivent pas intégralement le code actuel.

Depuis, le shell Kiosko a reçu le parcours d'authentification/choix du point de vente, le coffre de session AES-GCM Android Keystore, le PIN local, le verrouillage d'inactivité et l'initialisation de la base Room chiffrée. Le délai d'inactivité utilise désormais `SystemClock.elapsedRealtime()` avec validation de `Settings.Global.BOOT_COUNT` ; un timestamp absent, ancien ou associé à un autre démarrage provoque un verrouillage. Ces ajouts ont des tests JUnit source, mais les tests/build ne sont pas exécutés sur le HEAD actuel.

Le point d'entrée `ProductAppRoot` raccorde la gate Auth au workspace Kiosko. Les six autres applications restent en dehors de cette gate tant que leurs parcours spécifiques ne sont pas raccordés ; ne pas extrapoler la conformité Kiosko aux sept APK.

Le stockage hors ligne a une base chiffrée via SQLCipher et un passphrase protégé par Android Keystore. Les entités SMS et ledger de Kiosko sont désormais intégrées dans cette base commune, Room version 7. Le flux SMS conserve localement les champs structurés et n'envoie jamais le texte brut du SMS dans la file de synchronisation.

Le verrouillage d'inactivité et les composants de stockage/session restent **non certifiés** : aucun test Gradle/JUnit, aucune migration Room réelle sur base préexistante et aucun essai appareil n'a été exécuté sur le HEAD livré.

Les permissions `READ_SMS` et `RECEIVE_SMS` sont hard-restricted sur les versions Android concernées. Leur autorisation effective dépend aussi de l'installateur qui doit les allowlister ; l'écran de permission runtime ne garantit pas leur obtention. Les appareils et le canal exacts d'installation APK doivent être testés avant de valider l'import automatique.

**Statut courant de la tranche : IMPLÉMENTATION PARTIELLEMENT RACCORDÉE — JAUNE, NON VERTE.** Les changements sont consignés dans `STATUS.md` et `CONTINUITY.md`. Aucun workflow CI, migration distante, publication APK ou déploiement n'a été déclenché.
