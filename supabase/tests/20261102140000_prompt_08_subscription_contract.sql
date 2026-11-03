-- Prompt 0.8 PostgreSQL contract checks. Run in a disposable PostgreSQL 17 database
-- after migrations 0.2 through 0.8. This script makes no persistent data changes.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  v_rls boolean;
  v_definer boolean;
  v_config text[];
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema='public' AND table_name='subscriptions' AND column_name='grace_days'
      AND is_nullable='NO'
  ) THEN RAISE EXCEPTION 'subscriptions.grace_days must exist and be NOT NULL'; END IF;

  SELECT c.relrowsecurity INTO v_rls FROM pg_class c
    JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='public' AND c.relname='subscription_payment_claims';
  IF v_rls IS DISTINCT FROM true THEN RAISE EXCEPTION 'payment claims must have RLS enabled'; END IF;

  IF has_table_privilege('anon','public.subscription_payment_claims','SELECT')
     OR has_table_privilege('authenticated','public.subscription_payment_claims','SELECT') THEN
    RAISE EXCEPTION 'payment claim rows must not be directly readable through Data API';
  END IF;

  IF has_function_privilege('authenticated','private.subscription_access_allowed(uuid,timestamptz)','EXECUTE') THEN
    RAISE EXCEPTION 'private access helper must not be callable by authenticated clients';
  END IF;
  IF NOT has_function_privilege('service_role','private.subscription_access_allowed(uuid,timestamptz)','EXECUTE') THEN
    RAISE EXCEPTION 'service role must be able to use the access helper';
  END IF;
  IF has_function_privilege('authenticated','public.internal_subscription_access_allowed(uuid,timestamptz)','EXECUTE')
     OR NOT has_function_privilege('service_role','public.internal_subscription_access_allowed(uuid,timestamptz)','EXECUTE') THEN
    RAISE EXCEPTION 'Edge wrapper must be callable only by service role';
  END IF;

  SELECT p.prosecdef,p.proconfig INTO v_definer,v_config
  FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
  WHERE n.nspname='public' AND p.proname='subscription_review_payment_claim';
  IF v_definer IS DISTINCT FROM true THEN RAISE EXCEPTION 'manual review RPC must be SECURITY DEFINER'; END IF;
  IF NOT ('search_path=""' = ANY(COALESCE(v_config,ARRAY[]::text[]))) THEN
    RAISE EXCEPTION 'manual review RPC must pin an empty search_path';
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='public' AND p.proname='subscription_submit_payment_claim') THEN
    RAISE EXCEPTION 'payment claim RPC missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='public' AND p.proname='subscription_grant_provisional_access') THEN
    RAISE EXCEPTION '24-hour provisional access RPC missing';
  END IF;
END $$;

SELECT extensions.ok(true, 'Prompt 0.8 subscription contract passes');
SELECT * FROM extensions.finish();
