# Configuration du build Android Kiosko

Le login Android consomme le projet Supabase lié à Kiosko. L'APK ne doit jamais contenir une clé `service_role` ou une clé secrète Supabase.

## Paramètres requis

- `SUPABASE_URL` : URL du projet Supabase lié à Kiosko.
- `SUPABASE_PUBLISHABLE_KEY` : clé publique de type `sb_publishable_...`.

Projet lié actuellement observé : `https://fbdunsplvopdekniyfhx.supabase.co`.

Le build lit d'abord les propriétés Gradle `SUPABASE_URL` et `SUPABASE_PUBLISHABLE_KEY`. Le support des variables d'environnement `SUPABASE_URL` et `SUPABASE_PUBLISHABLE_KEY` est prévu pour les runners CI et les builds automatisés.

## Build local

Avec des propriétés Gradle :

```bash
gradle -PSUPABASE_URL="https://<project-ref>.supabase.co" \
  -PSUPABASE_PUBLISHABLE_KEY="sb_publishable_..." \
  assembleDebug
```

Ou avec des variables d'environnement :

```bash
export SUPABASE_URL="https://<project-ref>.supabase.co"
export SUPABASE_PUBLISHABLE_KEY="sb_publishable_..."
gradle assembleDebug
```

Ne jamais stocker le mot de passe d'un utilisateur, une clé privée, `service_role`, ou une clé Supabase secrète dans Gradle, BuildConfig, le dépôt ou un APK.

## Comportement en absence de configuration

Le point d'entrée Kiosko refuse l'accès au workspace et affiche une erreur de configuration ; il ne démarre pas une session locale sans avoir effectué au moins une authentification serveur préalable.

Les builds CI avec les paramètres absents peuvent réussir techniquement, mais l'APK affiche alors cet écran bloquant. Un build de validation vert ne suffit donc pas à certifier un APK prêt à être utilisé : le contrôle doit aussi vérifier que ces deux valeurs publiques sont présentes dans la configuration de distribution.
