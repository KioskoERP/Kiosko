-- Run after applying the three Prompt 0.2 migrations to a disposable LOCAL Supabase/PostgreSQL database only.
-- Catalog-only contract assertions; no business rows are inserted or modified.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  table_name text;
  -- Authenticated SELECT is intentional only for tables with tenant-scoped RLS.
  authenticated_select_tables text[] := ARRAY[
    'outlets','users','roles','user_roles','devices','clients','client_apps',
    'sales_reps','partners','payments','promo_codes','notifications',
    'notification_preferences','audit_log','app_versions','parser_rules','support_tickets'
  ];
  required_tables text[] := ARRAY[
    'organizations','outlets','users','roles','user_roles','devices','clients','client_apps',
    'sales_reps','partners','plans','subscriptions','payments','payment_matches','promo_codes',
    'referrals','partner_commissions','notifications','notification_preferences','audit_log',
    'app_versions','parser_rules','support_tickets','backups'
  ];
BEGIN
  FOREACH table_name IN ARRAY required_tables LOOP
    IF to_regclass(format('public.%I', table_name)) IS NULL THEN
      RAISE EXCEPTION 'Missing required Prompt 0.2 table public.%', table_name;
    END IF;
  END LOOP;

  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns AS ic
    WHERE ic.table_schema='public' AND ic.table_name='plans' AND ic.column_name='price_xaf' AND ic.data_type='bigint'
  ) THEN RAISE EXCEPTION 'plans.price_xaf bigint column missing'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns AS ic
    WHERE ic.table_schema='public' AND ic.table_name='subscriptions' AND ic.column_name='expires_at'
      AND ic.data_type='timestamp with time zone'
  ) THEN RAISE EXCEPTION 'subscriptions.expires_at timestamptz column missing'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='public.user_roles'::regclass AND conname='user_roles_outlet_same_organization_fk' AND contype='f'
  ) THEN RAISE EXCEPTION 'user_roles tenant/outlet composite FK missing'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
    WHERE schemaname='public' AND indexdef ILIKE 'CREATE UNIQUE INDEX%payment_matches%transaction_id%'
  ) THEN RAISE EXCEPTION 'payment_matches transaction unique index missing'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_trigger
    WHERE tgrelid='public.audit_log'::regclass AND tgname='audit_log_append_only' AND NOT tgisinternal
  ) THEN RAISE EXCEPTION 'audit_log append-only trigger missing'; END IF;

  FOREACH table_name IN ARRAY ARRAY[
    'outlets','users','roles','user_roles','devices','clients','client_apps','sales_reps','partners',
    'payments','payment_matches','promo_codes','referrals','partner_commissions','notifications',
    'notification_preferences','audit_log','app_versions','parser_rules','support_tickets','backups'
  ] LOOP
    IF NOT EXISTS (
      SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
      WHERE n.nspname='public' AND c.relname=table_name AND c.relrowsecurity
    ) THEN RAISE EXCEPTION 'RLS not enabled on public.%', table_name; END IF;

    IF has_table_privilege('anon', format('public.%I', table_name), 'SELECT') THEN
      RAISE EXCEPTION 'Unexpected anon SELECT grant on public.%', table_name;
    END IF;
    IF has_table_privilege('authenticated', format('public.%I', table_name), 'SELECT')
       AND NOT (table_name = ANY(authenticated_select_tables)) THEN
      RAISE EXCEPTION 'Unexpected authenticated SELECT grant on public.%', table_name;
    END IF;
  END LOOP;

  -- Positive assertions prevent accidental loss of required Data API access.
  -- GRANT makes a table addressable; the matching RLS policy still scopes rows.
  FOREACH table_name IN ARRAY authenticated_select_tables LOOP
    IF NOT has_table_privilege('authenticated', format('public.%I', table_name), 'SELECT') THEN
      RAISE EXCEPTION 'Missing authenticated SELECT grant on RLS-protected public.%', table_name;
    END IF;
  END LOOP;

  RAISE NOTICE 'Prompt 0.2 schema contract: PASS';
END $$;

SELECT extensions.ok(true, 'Prompt 0.2 schema contract passes');
SELECT * FROM extensions.finish();
