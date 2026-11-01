# Dictionnaire de données — socle commun Kiosko (Prompt 0.2)

Version 1.0 — 1 novembre 2026. Les migrations de ce lot sont additives par rapport à l'historique Supabase existant et restent préparées, non appliquées.

## Conventions globales

- Identifiants serveur : UUID (gen_random_uuid()), sauf journaux existants utilisant un identifiant bigint.
- Horodatages : timestamptz stockés en UTC; created_at et updated_at sont générés par défaut. Les colonnes updated_at des tables mutables sont entretenues par public.set_updated_at().
- Suppression douce : deleted_at pour les entités métier modifiables; l'audit reste append-only et n'a ni updated_at ni suppression douce.
- Montants : bigint en XAF, jamais float/double. Taux et pourcentages : numeric(7,4).
- Codes d'application autorisés : kiosko, bootik, zipple, naxa_services, cotiz, loyable, naxa_hotel, réunis dans kiosko_app_key.
- Métadonnées extensibles : jsonb, réservées aux options non structurantes et expurgées des secrets.
- RLS : les nouvelles tables sont activées en RLS dès leur création et restent sans politique permissive dans ce lot. Les politiques tenant/rôle sont livrées au Prompt 0.3; entre-temps, les nouvelles tables sont fermées aux rôles API ordinaires (deny-by-default).

## Tables du socle commun

| Table | Rôle / colonnes clés | Contraintes et index principaux |
|---|---|---|
| organizations | Tenant / entreprise : id, name, slug (hérité), legal_name, tax_id, status, metadata | Nom non vide; slug existant unique; statut contrôlé; dates et soft delete ajoutés à la table déjà déployée |
| outlets | Points de vente : organization_id, code, name, address, timezone, status | Code unique dans l'organisation; clé unique (organization_id,id) pour garantir la portée des rôles |
| users | Annuaire applicatif : auth_user_id, email, phone_e164, display_name, status, created_by | Liaison unique vers auth.users; email ou téléphone requis; E.164 contrôlé; recherche email insensible à la casse |
| roles | Catalogue de rôles : code, name, description, is_system | Code unique, code et libellé non vides |
| user_roles | Attribution de rôle : user_id, role_id, organization_id, outlet_id, granted_by, granted_at, revoked_at | UUID PK; FK composite garantissant que le point appartient à l'organisation; index uniques partiels pour portée globale/organisation/point et affectations actives |
| devices | Appareils : user_id, device_id, fcm_token, apk_signature_sha256, app, app_version_code, revoked_at | Unicité utilisateur/appareil/application active; empreinte SHA-256 hexadécimale de 64 caractères; version positive; Android uniquement |
| clients | Fiche client créée par l'administration : organization_id, client_code, display_name, phone_e164, email, created_by, status | Code client unique; créateur obligatoire; coordonnées contrôlées; clé unique (organization_id,id) pour rattacher un abonnement au bon tenant |
| client_apps | Autorisations par client : client_id, app, enabled, enabled_at, disabled_at, configured_by | PK (client_id,app); application contrôlée; cohérence activé/désactivé et dates |
| sales_reps | Commerciaux : user_id, code, territory, commission_rate, status | Un commercial par utilisateur; code unique; taux entre 0 et 100 |
| partners | Partenaires : organization_id, code, name, contact, commission_rate, status | Code unique; taux entre 0 et 100 |
| plans | Offres : code, app, tier_code, duration_days, price_xaf, features, active | La table existante est étendue; price_xaf est synchronisé avec l'ancien price_minor; durée positive; prix entier XAF |
| subscriptions | Abonnements : organization_id (hérité), client_id, app, plan_id, tier_code, status, starts_at, expires_at, auto_renew | La table existante est étendue; expires_at synchronisé avec l'ancien ends_at; date de fin après début; statut contrôlé; FK composée tenant/client |
| payments | Paiements : client_id, subscription_id, amount_xaf, currency, provider, provider_transaction_id, status, raw_payload_redacted | Montant strictement positif; devise XAF; unicité partielle provider/transaction; payload limité aux données provider allowlistées et expurgées |
| payment_matches | Rapprochement : payment_id, transaction_id, matched_by, matched_at, match_method | Un paiement et une transaction ne peuvent être rapprochés qu'une fois; transaction_id UNIQUE protège contre les accès concurrents |
| promo_codes | Promotions : code, discount_type, discount_value, starts_at, expires_at, max_redemptions, redemption_count, app | Code unique; type percent/fixed_xaf; pourcentage ≤100; dates cohérentes; compteur non négatif |
| referrals | Parrainage : referrer_client_id, referred_client_id, promo_code_id, status, dates de qualification/récompense | Client parrainé unique; auto-parrainage interdit |
| partner_commissions | Commissions : partner_id, payment_id, base_amount_xaf, rate, commission_xaf, status | Unicité partenaire/paiement; montants XAF non négatifs; taux 0–100 |
| notifications | Centre de notifications : recipient_user_id, app, event_key, title_key, body_key, payload, status, channel | Anti-doublon par destinataire/événement global ou par application; clés de traduction plutôt que texte UI figé |
| notification_preferences | Préférences : user_id, app, category, enabled, heures silencieuses, locale | Locale fr/en; heures de silence par paire; index uniques partiels pour préférence globale et préférence par application |
| audit_log | Audit immuable : actor_user_id, organization_id, action, entity_table, entity_id (text générique), avant/après, raison, corrélation, appareil | Index entité/organisation/acteur et date; trigger interdit UPDATE/DELETE; aucun SMS brut, PIN, OTP ni secret |
| app_versions | Versions APK : app, version_name, version_code, min_supported_version_code, SDK min/cible, canal, caractère obligatoire, notes, checksum, stockage | Unicité application/version; version minimale ≤ version courante; canaux dev/staging/prod; checksum SHA-256 |
| parser_rules | Règles SMS versionnées : app, provider_code, version, rule_name, rule_definition, dates d'effet, enabled | Version positive; période cohérente; index uniques partiels global/par application; ne contient aucun SMS source ni PIN/OTP |
| support_tickets | Support : client_id, created_by, app, subject, description, status, priority, assigned_to, resolved_at | Statuts et priorités contrôlés; index de file et client |
| backups | Registre de sauvegardes : backup_scope, storage_reference, status, dates, checksum, taille, initiated_by, metadata | Taille non négative; checksum SHA-256; dates cohérentes; référence = clé/chemin de stockage privé, jamais secret ni URL signée durable |
| sync_queue (SQLite/Room) | File locale : operation_id, organisation/appareil/app, entité locale, type d'opération, payload, version serveur, état, tentatives, reprise, résultat | UUID d'idempotence généré une seule fois; payload JSON métier expurgé; états pending, processing, succeeded, retry, conflict, dead_letter; index de reprise et d'entité |

## Compatibilité avec le schéma déjà présent

Le projet possède déjà les tables organizations, profiles, organization_members, app_installations, audit_events, plans, subscriptions, payment_records, localized_content et sync_receipts. Les migrations 0.2 sont donc incrémentales :

- organizations, plans et subscriptions sont étendues, pas recréées.
- profiles reste le profil Auth historique; users est l'annuaire applicatif rattachable à auth.users. Le mapping et les politiques d'accès sont traités au Prompt 0.3/0.4.
- organization_members reste l'ancien modèle de membership; roles/user_roles forment le modèle d'affectation de rôles détaillé attendu pour la suite.
- app_installations représente l'activation d'une application au niveau de l'organisation; client_apps représente l'autorisation d'application par client.
- audit_events reste le journal historique; audit_log est le journal métier append-only détaillé.
- payment_records est conservée pour compatibilité; payments devient la structure de référence pour les paiements client détaillés.
- localized_content reste le dépôt de contenus administrables FR/EN existant.
- sync_receipts reste le reçu serveur de mutation/idempotence; sync_queue est la file locale SQLite de l'appareil. Ce sont deux rôles complémentaires.

L'état observé avant préparation de ces migrations indiquait zéro ligne dans chacune des dix tables existantes. Les anciennes colonnes restent néanmoins conservées pour éviter une rupture implicite.

## Synchronisation et file locale sync_queue

1. L'application écrit la modification métier et sa ligne sync_queue dans la même transaction Room/SQLite. operation_id est un UUID stable créé une seule fois.
2. Le Worker sélectionne pending et retry, prend un bail (processing_lease_until) puis marque processing et incrémente attempts.
3. L'API reçoit operation_id, device_id, app_key, l'organisation, l'entité et la version serveur de base. Elle enregistre le résultat dans sync_receipts et garantit l'idempotence côté serveur.
4. Succès : succeeded, server_record_id, server_created_at, completed_at.
5. Erreur transitoire : retry, next_attempt_at avec backoff exponentiel et jitter; le bail expiré permet de reprendre une ligne processing après arrêt brutal.
6. Divergence métier : conflict visible, jamais résolue silencieusement pour un montant; une correction est une nouvelle opération append_correction.
7. Erreur définitive : dead_letter et code stable expurgé; assistance requise.

Le contenu de payload_json ne doit jamais contenir de PIN, OTP, mot de passe, jeton, SMS brut ou secret provider. La stratégie complète de fusion, d'ordre et de reprise est détaillée dans le Prompt 0.5.

## Transactions et concurrence

- payment_matches.transaction_id est unique globalement, et payment_id est unique : deux sessions concurrentes ne peuvent rapprocher le même identifiant ou paiement.
- Le traitement métier doit faire un INSERT ... ON CONFLICT et ne déclencher activation/crédit qu'après avoir obtenu le rapprochement; une contrainte unique seule ne remplace pas cette transaction métier.
- La consommation d'un code promo avec plafond doit verrouiller la ligne ou faire un UPDATE ... WHERE redemption_count < max_redemptions RETURNING ... dans la même transaction que l'attribution. Ne jamais faire SELECT puis incrément séparé.
- raw_payload_redacted doit être construit par allowlist des champs provider; ne jamais y déposer un payload brut non audité.
- L'audit est append-only; une correction se matérialise par une nouvelle entrée.

## Périmètre de sécurité

- Les nouvelles tables sont sous RLS activée sans politiques ouvertes. Prompt 0.3 ajoutera les politiques et fonctions helper.
- Aucune donnée SMS brute, PIN, OTP, secret d'authentification ou payload provider non expurgé n'est stockée dans le schéma commun.
- backups.storage_reference et app_versions.download_storage_key contiennent des clés/chemins de stockage privés, pas des liens signés persistants.
- Les décisions de paiements et de soldes restent effectuées/confirmées par un humain, jamais par l'IA seule.
