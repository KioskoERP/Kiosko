# Fournisseur IA optionnel — Prompt 0.12

Le moteur local ne dépend d'aucun fournisseur. L'appel distant est désactivé par défaut et ne fonctionne que si `AI_API_URL`, `AI_API_KEY` et `AI_MODEL` sont définis comme secrets de l'Edge Function `ai-insights`.

## Option compatible gratuite (quotas limités)

La documentation officielle Google indique que `gemini-3.1-flash-lite` possède actuellement un niveau standard Free Tier sans frais de tokens, soumis à des limites d'accès et de débit. Google indique également que les contenus du niveau gratuit peuvent être utilisés pour améliorer ses produits. Ce niveau ne doit donc pas être traité comme une offre illimitée ni comme une garantie de gratuité permanente.

Configuration exemple à saisir uniquement dans les secrets du projet de test (jamais dans `admin-web`, Gradle, APK ou dépôt) :

```text
AI_API_URL=https://generativelanguage.googleapis.com/v1beta/openai/chat/completions
AI_MODEL=gemini-3.1-flash-lite
AI_API_KEY=<clé Google AI Studio conservée comme secret Edge>
```

Google documente la compatibilité OpenAI et le point d'accès `https://generativelanguage.googleapis.com/v1beta/openai/`. Le code transmet uniquement les sept agrégats numériques autorisés et refuse les champs non listés, les identifiants personnels, les textes bruts, NaN et Infinity. Aucun SMS, numéro, nom, adresse ou identifiant client n'est envoyé.

**Prudence données :** même agrégés, les indicateurs peuvent être commercialement sensibles. Le fournisseur n'est pas configuré dans ce lot ; son activation nécessite l'accord du propriétaire sur le transfert des agrégats vers Google et sur les conditions du niveau Free Tier. Sans secrets, l'Edge Function répond `mode=offline` et les fonctions locales restent disponibles. Aucune facturation ou mise à niveau payante ne doit être activée.

Références officielles consultées le 2 novembre 2026 :
- Gemini API pricing : https://ai.google.dev/gemini-api/docs/pricing
- OpenAI compatibility : https://ai.google.dev/gemini-api/docs/openai/
