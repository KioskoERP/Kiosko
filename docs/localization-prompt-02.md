# Convention de localisation — Prompt 0.2

- Langues initiales : français (fr) et anglais (en).
- Les chaînes d'interface utilisent des clés stables, jamais le texte affiché.
- Le français est la langue de référence fonctionnelle ; toute clé visible doit avoir sa traduction anglaise avant livraison.
- Formats date, heure, nombre et devise via les API de locale, pas par concaténation.
- Ne pas traduire automatiquement les données utilisateur ou identifiants métier.
- Les contenus administrables utilisent localized_content(content_key, locale, value).
- Android : ressources values/strings.xml et values-en/strings.xml.
- Vérifier les clés manquantes, doublons et textes d'interface codés en dur.
