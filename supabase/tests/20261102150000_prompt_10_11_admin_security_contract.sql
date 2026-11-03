-- Local PostgreSQL contract check for Prompts 0.10–0.11.
-- Run only after migrations 0.2–0.11 on a disposable PostgreSQL/Supabase-compatible database.
-- Read-only: no fixture rows are inserted and no production database is targeted.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  v_table text;
  v_function regprocedure;
  v_proc record;
  v_required_tables text[] := ARRAY[
    'network_catalog','admin_settings','admin_audit_events','admin_subscription_gifts',
    'apk_signing_keys','app_signature_incidents'
  ];
  v_required_functions regprocedure[] := ARRAY[
    'private.admin_gift_subscription_months(uuid,uuid,integer,text)'::regprocedure,
    'public.admin_gift_subscription_months(uuid,uuid,integer,text)'::regprocedure,
    'private.admin_review_payment(uuid,uuid,boolean,text,text)'::regprocedure,
    'public.admin_review_payment(uuid,uuid,boolean,text,text)'::regprocedure,
    'private.admin_dashboard_metrics(uuid)'::regprocedure,
    'public.admin_dashboard_metrics(uuid)'::regprocedure,
    'private.admin_client_subscription_action(uuid,uuid,text,text)'::regprocedure,
    'public.admin_client_subscription_action(uuid,uuid,text,text)'::regprocedure,
    'private.admin_save_promo_code(uuid,uuid,text,text,bigint,timestamptz,timestamptz,integer,public.kiosko_app_key,boolean)'::regprocedure,
    'public.admin_save_promo_code(uuid,uuid,text,text,bigint,timestamptz,timestamptz,integer,public.kiosko_app_key,boolean)'::regprocedure,
    'private.admin_register_signed_release(uuid,public.kiosko_app_key,text,bigint,bigint,boolean,text,text,text,jsonb,bigint,text)'::regprocedure,
    'public.admin_register_signed_release(uuid,public.kiosko_app_key,text,bigint,bigint,boolean,text,text,text,jsonb,bigint,text)'::regprocedure
  ];
BEGIN
  FOREACH v_table IN ARRAY v_required_tables LOOP
    IF to_regclass('public.' || v_table) IS NULL THEN
      RAISE EXCEPTION 'Missing required admin security table: public.%', v_table;
    END IF;
    IF NOT (SELECT relrowsecurity FROM pg_class WHERE oid=to_regclass('public.' || v_table)) THEN
      RAISE EXCEPTION 'RLS is not enabled on public.%', v_table;
    END IF;
  END LOOP;

  FOREACH v_function IN ARRAY v_required_functions LOOP
    SELECT p.prosecdef, p.proconfig INTO v_proc FROM pg_proc p WHERE p.oid=v_function;
    IF v_proc.prosecdef IS NULL THEN RAISE EXCEPTION 'Missing required function: %',v_function; END IF;
    IF has_function_privilege('anon',v_function,'EXECUTE')
       OR has_function_privilege('authenticated',v_function,'EXECUTE') THEN
      RAISE EXCEPTION 'Client role unexpectedly has EXECUTE on %',v_function;
    END IF;
    IF NOT has_function_privilege('service_role',v_function,'EXECUTE') THEN
      RAISE EXCEPTION 'service_role is missing EXECUTE on %',v_function;
    END IF;
    IF v_function::text LIKE 'private.%' THEN
      IF v_proc.prosecdef IS DISTINCT FROM true THEN RAISE EXCEPTION 'Private helper must be SECURITY DEFINER: %',v_function; END IF;
      IF NOT COALESCE(v_proc.proconfig,ARRAY[]::text[]) @> ARRAY['search_path=""']::text[] THEN
        RAISE EXCEPTION 'Private helper has no locked empty search_path: %',v_function;
      END IF;
    ELSE
      IF v_proc.prosecdef IS DISTINCT FROM false THEN RAISE EXCEPTION 'Public wrapper must be SECURITY INVOKER: %',v_function; END IF;
    END IF;
  END LOOP;

  IF NOT EXISTS (SELECT 1 FROM pg_attribute WHERE attrelid='public.app_versions'::regclass AND attname='signing_certificate_sha256' AND NOT attisdropped)
     OR NOT EXISTS (SELECT 1 FROM pg_attribute WHERE attrelid='public.app_versions'::regclass AND attname='download_url' AND NOT attisdropped) THEN
    RAISE EXCEPTION 'Prompt 0.11 app_versions columns missing';
  END IF;
  RAISE NOTICE 'Prompt 0.10–0.11 admin security contract: PASS';
END $$;

SELECT extensions.ok(true, 'Prompt 0.10–0.11 admin security contract passes');
SELECT * FROM extensions.finish();
