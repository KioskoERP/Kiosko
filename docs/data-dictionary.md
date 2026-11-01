# Dictionnaire de données — socle partagé (Prompt 0.2)

> Brouillon de conception. Les migrations ne sont pas appliquées à Supabase et n'ont pas encore été validées sur PostgreSQL.

| Table | Rôle | Champs clés |
|---|---|---|
| organizations | Tenant / entreprise | id, name, slug |
| profiles | Profil lié à Auth | id, display_name, preferred_locale |
| organization_members | Appartenance et rôle | organization_id, user_id, role |
| app_installations | Apps activées par tenant | organization_id, app_code, enabled, settings |
| audit_events | Journal d'audit | actor_user_id, event_type, entity_type, payload |
| plans | Catalogue d'abonnements | code, price_minor, currency, interval_unit |
| subscriptions | État d'abonnement | organization_id, plan_id, status, starts_at, ends_at |
| payment_records | Paiements | amount_minor, currency, status, provider_reference |
| localized_content | Contenu FR/EN | content_key, locale, value |
| sync_receipts | Idempotence et résultat de synchronisation | device_id, client_mutation_id, outcome |

Principes : UUID serveur, montants en unités mineures entières, dates avec fuseau, JSONB pour métadonnées, clés d'idempotence pour mutations hors ligne. Les rôles et permissions restent à affiner avant RLS.
