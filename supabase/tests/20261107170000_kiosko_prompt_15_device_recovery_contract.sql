-- Kiosko Prompt 1.5 — rescue-device recovery contract.
-- Run ONLY after migrations 0.2–0.6 and 20261107170000_kiosko_prompt_15_device_recovery.sql
-- on a disposable local PostgreSQL/Supabase database. No production migration is performed here.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  trigger_count integer;
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema='public' AND table_name='devices' AND column_name='last_sms_sync_at'
  ) THEN
    RAISE EXCEPTION 'devices.last_sms_sync_at is missing';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
    WHERE schemaname='public' AND indexname='devices_kiosko_sms_watermark_idx'
  ) THEN
    RAISE EXCEPTION 'Kiosko device watermark index is missing';
  END IF;

  SELECT count(*) INTO trigger_count
  FROM pg_trigger
  WHERE NOT tgisinternal
    AND (
      (tgrelid='public.devices'::regclass AND tgname='kiosko_new_device_owner_notice')
      OR (tgrelid='public.sync_receipts'::regclass AND tgname='kiosko_sms_sync_watermark_from_receipt')
    );
  IF trigger_count <> 2 THEN
    RAISE EXCEPTION 'Expected both Prompt 1.5 device and SMS-watermark triggers; found %',trigger_count;
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='private' AND p.proname='note_kiosko_sms_sync_watermark' AND p.prosecdef
  ) THEN
    RAISE EXCEPTION 'SMS watermark trigger function must be SECURITY DEFINER';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='private' AND p.proname='notify_kiosko_new_device_to_owner' AND p.prosecdef
  ) THEN
    RAISE EXCEPTION 'Owner device notification trigger function must be SECURITY DEFINER';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname='public' AND p.proname='kiosko_sms_import_watermark' AND NOT p.prosecdef
      AND pg_get_function_identity_arguments(p.oid)='p_device_id text, p_organization_id uuid, p_outlet_id uuid'
  ) THEN
    RAISE EXCEPTION 'Public SMS watermark wrapper must exist as SECURITY INVOKER';
  END IF;

  IF NOT has_function_privilege('authenticated','public.kiosko_sms_import_watermark(text,uuid,uuid)','EXECUTE')
     OR has_function_privilege('anon','public.kiosko_sms_import_watermark(text,uuid,uuid)','EXECUTE')
     OR has_function_privilege('anon','private.kiosko_sms_import_watermark(text,uuid,uuid)','EXECUTE') THEN
    RAISE EXCEPTION 'SMS watermark RPC grants are too broad or missing';
  END IF;

  IF NOT has_function_privilege('authenticated','public.register_current_device(text,text,uuid,uuid,bigint,text)','EXECUTE') THEN
    RAISE EXCEPTION 'Authenticated Kiosko users must be able to register their own device';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_trigger
    WHERE tgrelid='public.devices'::regclass
      AND tgname='kiosko_new_device_owner_notice'
      AND NOT tgisinternal
  ) THEN
    RAISE EXCEPTION 'Owner notification on device registration is missing';
  END IF;

  RAISE NOTICE 'Kiosko Prompt 1.5 device recovery contract: PASS';
END $$;

SELECT extensions.ok(true, 'Kiosko Prompt 1.5 device recovery contract passes');
SELECT * FROM extensions.finish();
