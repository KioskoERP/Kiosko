-- Prompt 0.5 catalog/security contract.
-- Run ONLY after migrations 0.2, 0.3, 0.4 and 0.5 on disposable local PostgreSQL/Supabase.
-- No user or business rows are inserted or modified.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  child text;
  expected_children text[] := ARRAY[
    'sync_documents_kiosko','sync_documents_bootik','sync_documents_zipple',
    'sync_documents_naxa_services','sync_documents_cotiz','sync_documents_loyable','sync_documents_naxa_hotel'
  ];
  c text;
BEGIN
  IF to_regclass('public.sync_documents') IS NULL THEN RAISE EXCEPTION 'sync_documents missing'; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_partitioned_table WHERE partrelid='public.sync_documents'::regclass) THEN
    RAISE EXCEPTION 'sync_documents is not partitioned';
  END IF;
  FOREACH child IN ARRAY expected_children LOOP
    IF to_regclass(format('public.%I',child)) IS NULL THEN RAISE EXCEPTION 'Missing partition %',child; END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid=to_regclass(format('public.%I',child)) AND relrowsecurity) THEN
      RAISE EXCEPTION 'RLS is not enabled on %',child;
    END IF;
    IF has_table_privilege('anon',format('public.%I',child),'SELECT')
       OR has_table_privilege('authenticated',format('public.%I',child),'SELECT') THEN
      RAISE EXCEPTION 'Client role has direct read access to %',child;
    END IF;
    IF NOT has_table_privilege('service_role',format('public.%I',child),'INSERT') THEN
      RAISE EXCEPTION 'service_role cannot insert into %',child;
    END IF;
  END LOOP;
  FOREACH c IN ARRAY ARRAY['outlet_id','app_key','operation_type','actor_user_id','server_version','error_code','processed_at'] LOOP
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
      WHERE table_schema='public' AND table_name='sync_receipts' AND column_name=c) THEN
      RAISE EXCEPTION 'Missing sync_receipts.%',c;
    END IF;
  END LOOP;
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public'
    AND indexname='sync_receipts_device_operation_unique') THEN
    RAISE EXCEPTION 'Sync idempotency unique index missing';
  END IF;
  IF has_function_privilege('authenticated','public.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb)','EXECUTE')
     OR NOT has_function_privilege('service_role','public.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb)','EXECUTE') THEN
    RAISE EXCEPTION 'apply_sync_batch must be service_role-only';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='public' AND p.proname='apply_sync_batch' AND NOT p.prosecdef) THEN
    RAISE EXCEPTION 'Public apply_sync_batch wrapper must be SECURITY INVOKER';
  END IF;
  IF NOT has_function_privilege('service_role','private.sync_payload_is_safe(jsonb)','EXECUTE')
     OR has_function_privilege('authenticated','private.sync_payload_is_safe(jsonb)','EXECUTE') THEN
    RAISE EXCEPTION 'sync_payload_is_safe grants are incorrect';
  END IF;
  RAISE NOTICE 'Prompt 0.5 offline sync contract: PASS';
END $$;

SELECT extensions.ok(true, 'Prompt 0.5 offline sync contract passes');
SELECT * FROM extensions.finish();
