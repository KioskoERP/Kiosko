-- Prompt 0.4 catalog/security contract.
-- Run ONLY after migrations 0.2, 0.3 and 0.4 on disposable local PostgreSQL/Supabase.
-- No user or business rows are inserted or modified.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  t text;
  required_tables text[] := ARRAY['account_security'];
  required_columns text[] := ARRAY['organization_id','outlet_id','auth_session_id','revoked_reason'];
  c text;
BEGIN
  FOREACH t IN ARRAY required_tables LOOP
    IF to_regclass(format('public.%I',t)) IS NULL THEN
      RAISE EXCEPTION 'Missing Prompt 0.4 table public.%',t;
    END IF;
  END LOOP;
  IF to_regclass('private.login_attempt_locks') IS NULL THEN
    RAISE EXCEPTION 'Missing private.login_attempt_locks';
  END IF;
  IF to_regclass('private.manual_password_reset_requests') IS NULL THEN
    RAISE EXCEPTION 'Missing private.manual_password_reset_requests';
  END IF;
  FOREACH c IN ARRAY required_columns LOOP
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema='public' AND table_name='devices' AND column_name=c) THEN
      RAISE EXCEPTION 'Missing devices.%',c;
    END IF;
  END LOOP;
  IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='public.account_security'::regclass AND relrowsecurity) THEN
    RAISE EXCEPTION 'account_security RLS is not enabled';
  END IF;
  IF has_table_privilege('anon','public.account_security','SELECT')
     OR has_table_privilege('authenticated','public.account_security','SELECT') THEN
    RAISE EXCEPTION 'account_security is exposed to client roles';
  END IF;
  IF NOT has_table_privilege('service_role','public.account_security','SELECT')
     OR NOT has_table_privilege('service_role','public.account_security','UPDATE') THEN
    RAISE EXCEPTION 'service_role cannot manage account_security';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='public' AND p.proname='can_provision_account' AND NOT p.prosecdef) THEN
    RAISE EXCEPTION 'can_provision_account must be SECURITY INVOKER';
  END IF;
  IF NOT has_function_privilege('authenticated','public.can_provision_account(uuid,uuid,text)','EXECUTE')
     OR has_function_privilege('anon','public.can_provision_account(uuid,uuid,text)','EXECUTE') THEN
    RAISE EXCEPTION 'can_provision_account grants are incorrect';
  END IF;
  IF has_function_privilege('authenticated','public.finalize_client_account(uuid,text,text,text,text,text,text,text,jsonb,integer,numeric)','EXECUTE')
     OR NOT has_function_privilege('service_role','public.finalize_client_account(uuid,text,text,text,text,text,text,text,jsonb,integer,numeric)','EXECUTE') THEN
    RAISE EXCEPTION 'finalize_client_account must be service_role-only';
  END IF;
  IF has_function_privilege('authenticated','public.complete_first_password_change(uuid)','EXECUTE')
     OR NOT has_function_privilege('service_role','public.complete_first_password_change(uuid)','EXECUTE') THEN
    RAISE EXCEPTION 'complete_first_password_change must be service_role-only';
  END IF;
  IF NOT has_function_privilege('authenticated','public.register_current_device(text,text,uuid,uuid,bigint,text)','EXECUTE') THEN
    RAISE EXCEPTION 'authenticated cannot register its own device';
  END IF;
  RAISE NOTICE 'Prompt 0.4 admin provisioning contract: PASS';
END $$;

SELECT extensions.ok(true, 'Prompt 0.4 admin provisioning contract passes');
SELECT * FROM extensions.finish();
