# Mise en route locale — espace admin Kiosko (Prompt 0.10)

## Pré-requis

- Les migrations du socle sont installées dans une base PostgreSQL/Supabase de test dans l'ordre 0.2 → 0.9.
- La migration `20261102150000_prompt_10_admin_console.sql` est appliquée à cette base de test.
- L'Edge Function `admin-console` et l'Edge Function déjà fournie par le Prompt 0.4 `admin-provision-account` sont déployées sur un projet de test après autorisation dédiée.
- Un utilisateur admin possède une ligne `users` liée à son utilisateur Auth et un rôle global `platform_admin` dans `user_roles`.
- MFA TOTP est activé dans les paramètres Auth du projet. Le compte admin doit avoir un facteur TOTP vérifié et un niveau de session AAL2.

## Configurer et ouvrir la PWA en local

1. Copier `admin-web/config.example.js` vers `admin-web/config.js`.
2. Remplacer les deux valeurs d'exemple par l'URL du projet et sa clé **publishable/anon**. Ne jamais y placer `service_role`, mot de passe, clé IA ou keystore.
3. Depuis la racine du dépôt, lancer `python3 -m http.server 8080 --directory admin-web`.
4. Ouvrir `http://localhost:8080`. Le service worker exige un contexte sécurisé ; `localhost` est reconnu par les navigateurs comme contexte de développement.
5. Se connecter par e-mail/mot de passe, enrôler ou sélectionner le facteur TOTP, puis saisir le code à six chiffres.

## Variables côté Edge Function

`admin-console` exige `ADMIN_ALLOWED_ORIGIN` et refuse si cette variable est absente. En test local, utiliser exactement `http://localhost:8080`; en environnement hébergé, mettre uniquement l'origine HTTPS réellement utilisée, sans chemin final. Ne pas ouvrir une origine générique `*`.

Les Edge Functions ont besoin de `SUPABASE_URL`, `SUPABASE_ANON_KEY` et `SUPABASE_SERVICE_ROLE_KEY` côté serveur. La service-role key ne quitte jamais l'environnement Supabase.

## Ordre des migrations

Appliquer d'abord 0.2 et 0.3 du dépôt actuel, puis 0.4, 0.5, 0.6, 0.7, 0.8 et 0.9 dans l'ordre horodaté. Ensuite seulement appliquer `20261102150000_prompt_10_admin_console.sql`, puis `20261102160000_prompt_11_apk_security_exports.sql`. Tester les migrations sur une base PostgreSQL jetable avant tout environnement partagé.

Les migrations ne sont pas appliquées par cette livraison. Les fichiers `config.js`, identifiants réels, clés de service et données réelles ne sont pas inclus.

## Limites

Le présent lot n'a pas été exécuté sur un projet Supabase connecté. La configuration MFA, le rôle `platform_admin`, l'origine autorisée et les secrets Edge Function doivent être configurés et vérifiés par l'administrateur du projet avant recette intégrée.
