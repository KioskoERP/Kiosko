-- Kiosko — exigence 1.2 — Kiosko SMS duplicate transaction fraud guard.
-- Run after all migrations through 20261104100000 on disposable local PostgreSQL/Supabase.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  v_trigger_count integer;
BEGIN
  IF to_regclass('public.kiosko_sms_duplicate_fraud_alerts') IS NULL THEN
    RAISE EXCEPTION 'Kiosko SMS duplicate fraud alert table missing';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_class
    WHERE oid='public.kiosko_sms_duplicate_fraud_alerts'::regclass AND relrowsecurity
  ) THEN RAISE EXCEPTION 'Kiosko SMS fraud alerts must have RLS enabled'; END IF;
  IF has_table_privilege('anon','public.kiosko_sms_duplicate_fraud_alerts','SELECT')
     OR has_table_privilege('authenticated','public.kiosko_sms_duplicate_fraud_alerts','SELECT')
     OR has_table_privilege('authenticated','public.kiosko_sms_duplicate_fraud_alerts','INSERT') THEN
    RAISE EXCEPTION 'Client roles must not access server-owned fraud alerts directly';
  END IF;
  IF NOT has_table_privilege('service_role','public.kiosko_sms_duplicate_fraud_alerts','INSERT')
     OR NOT has_table_privilege('service_role','public.kiosko_sms_duplicate_fraud_alerts','SELECT') THEN
    RAISE EXCEPTION 'service_role must manage Kiosko SMS fraud alerts';
  END IF;
  SELECT count(*) INTO v_trigger_count
  FROM pg_trigger
  WHERE NOT tgisinternal
    AND tgname IN ('kiosko_sms_transaction_identity_guard','sync_receipts_duplicate_sms_fraud');
  IF v_trigger_count <> 2 THEN RAISE EXCEPTION 'Expected both Kiosko SMS duplicate fraud triggers'; END IF;
  IF NOT has_function_privilege('service_role','private.validate_kiosko_sms_transaction_identity()','EXECUTE')
     OR has_function_privilege('authenticated','private.validate_kiosko_sms_transaction_identity()','EXECUTE') THEN
    RAISE EXCEPTION 'SMS identity trigger function grants are incorrect';
  END IF;
  RAISE NOTICE 'Kiosko SMS duplicate fraud guard contract: PASS';
END $$;

SELECT extensions.ok(true, 'Kiosko SMS duplicate fraud guard contract passes');
SELECT * FROM extensions.finish();
