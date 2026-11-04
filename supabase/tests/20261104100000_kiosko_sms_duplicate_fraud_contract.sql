-- Kiosko — behavioral contract for duplicate Orange Money SMS transaction IDs.
-- Run after all migrations through 20261104100000 on disposable local PostgreSQL/Supabase.
-- Fixtures use a random organization and are explicitly removed before the test ends.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  v_org uuid := gen_random_uuid();
  v_outlet_a uuid := gen_random_uuid();
  v_outlet_b uuid := gen_random_uuid();
  v_first_a uuid := gen_random_uuid();
  v_first_b uuid := gen_random_uuid();
  v_duplicate_document uuid := gen_random_uuid();
  v_invalid_document uuid := gen_random_uuid();
  v_operation_id uuid := gen_random_uuid();
  v_generic_operation_id uuid := gen_random_uuid();
  v_transaction_id text := 'CI240405.1603.B97002';
  v_entity_key text := 'sms:orange_money:CI240405.1603.B97002';
  v_receipt public.sync_receipts%ROWTYPE;
  v_duplicate_receipt public.sync_receipts%ROWTYPE;
  v_alert public.kiosko_sms_duplicate_fraud_alerts%ROWTYPE;
  v_alert_count integer;
  v_outlet_a_count integer;
  v_outlet_b_count integer;
  v_mismatch_rejected boolean := false;
BEGIN
  -- Catalog, grants and trigger installation.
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
  -- Partitioned-table triggers are cloned to child partitions. Count only
  -- the two declarations on the parent sync_documents table and sync_receipts.
  IF (
    SELECT count(*) FROM pg_trigger
    WHERE NOT tgisinternal
      AND (
        (tgname='kiosko_sms_transaction_identity_guard'
          AND tgrelid='public.sync_documents'::regclass)
        OR
        (tgname='sync_receipts_duplicate_sms_fraud'
          AND tgrelid='public.sync_receipts'::regclass)
      )
  ) <> 2 THEN RAISE EXCEPTION 'Expected both Kiosko SMS duplicate fraud parent triggers'; END IF;
  IF NOT has_function_privilege('service_role','private.validate_kiosko_sms_transaction_identity()','EXECUTE')
     OR has_function_privilege('authenticated','private.validate_kiosko_sms_transaction_identity()','EXECUTE') THEN
    RAISE EXCEPTION 'SMS identity trigger function grants are incorrect';
  END IF;
  IF NOT has_function_privilege('service_role','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE')
     OR has_function_privilege('authenticated','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE') THEN
    RAISE EXCEPTION 'SMS fraud trigger function grants are incorrect';
  END IF;
  IF NOT has_function_privilege('service_role','public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])','EXECUTE')
     OR has_function_privilege('authenticated','public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])','EXECUTE')
     OR has_function_privilege('anon','public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])','EXECUTE') THEN
    RAISE EXCEPTION 'Persisted SMS receipt status RPC grants are incorrect';
  END IF;
  IF NOT has_function_privilege('service_role','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE')
     OR has_function_privilege('authenticated','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE') THEN
    RAISE EXCEPTION 'SMS fraud trigger function grants are incorrect';
  END IF;

  -- Create two independent points of sale in one tenant.
  INSERT INTO public.organizations(id,name,slug)
  VALUES(v_org,'Kiosko duplicate SMS contract test','kiosko-sms-test-' || replace(v_org::text,'-',''));
  INSERT INTO public.outlets(id,organization_id,code,name)
  VALUES
    (v_outlet_a,v_org,'TEST-A','Test outlet A'),
    (v_outlet_b,v_org,'TEST-B','Test outlet B');

  -- The canonical key must be unique inside one outlet, but isolated across outlets.
  INSERT INTO public.sync_documents(
    app_key,id,organization_id,outlet_id,entity_type,entity_key,payload,is_immutable
  ) VALUES (
    'kiosko',v_first_a,v_org,v_outlet_a,'sms_transaction',v_entity_key,
    jsonb_build_object('provider_code','orange_money','transaction_id',v_transaction_id),true
  );
  INSERT INTO public.sync_documents(
    app_key,id,organization_id,outlet_id,entity_type,entity_key,payload,is_immutable
  ) VALUES (
    'kiosko',v_first_b,v_org,v_outlet_b,'sms_transaction',v_entity_key,
    jsonb_build_object('provider_code','orange_money','transaction_id',v_transaction_id),true
  );

  -- A second new document with the same canonical key at outlet A must lose.
  INSERT INTO public.sync_documents(
    app_key,id,organization_id,outlet_id,entity_type,entity_key,payload,is_immutable
  ) VALUES (
    'kiosko',v_duplicate_document,v_org,v_outlet_a,'sms_transaction',v_entity_key,
    jsonb_build_object('provider_code','orange_money','transaction_id',v_transaction_id),true
  ) ON CONFLICT DO NOTHING;

  SELECT count(*) INTO v_outlet_a_count
  FROM public.sync_documents
  WHERE organization_id=v_org AND outlet_id=v_outlet_a
    AND entity_type='sms_transaction' AND entity_key=v_entity_key;
  SELECT count(*) INTO v_outlet_b_count
  FROM public.sync_documents
  WHERE organization_id=v_org AND outlet_id=v_outlet_b
    AND entity_type='sms_transaction' AND entity_key=v_entity_key;
  IF v_outlet_a_count <> 1 OR v_outlet_b_count <> 1 THEN
    RAISE EXCEPTION 'Canonical transaction scope is wrong: outlet A %, outlet B %',
      v_outlet_a_count,v_outlet_b_count;
  END IF;

  -- The database must reject any attempt to provide a non-canonical entity key.
  BEGIN
    INSERT INTO public.sync_documents(
      app_key,id,organization_id,outlet_id,entity_type,entity_key,payload,is_immutable
    ) VALUES (
      'kiosko',v_invalid_document,v_org,v_outlet_a,'sms_transaction',
      'sms:orange_money:NOT-THE-TRANSACTION-ID',
      jsonb_build_object('provider_code','orange_money','transaction_id',v_transaction_id),true
    );
  EXCEPTION WHEN SQLSTATE '22023' THEN
    v_mismatch_rejected := true;
  END;
  IF NOT v_mismatch_rejected THEN
    RAISE EXCEPTION 'A non-canonical SMS entity key was not rejected';
  END IF;

  -- Simulate the exact receipt envelope produced when apply_sync_batch loses
  -- the immutable sync_documents insert race (the trigger must rewrite it).
  INSERT INTO public.sync_receipts(
    organization_id,outlet_id,device_id,client_mutation_id,entity_type,entity_id,
    outcome,server_payload,app_key,operation_type,error_code
  ) VALUES (
    v_org,v_outlet_a,'contract-device',v_operation_id,'sms_transaction',v_first_a::text,
    'conflict',
    jsonb_build_object(
      'operation_id',v_operation_id,
      'outcome','conflict',
      'error_code','SERVER_RECORD_WINS',
      'server_payload',jsonb_build_object(
        'id',v_first_a,
        'payload',jsonb_build_object(
          'provider_code','orange_money',
          'transaction_id',v_transaction_id,
          'amount_xaf',2500
        )
      )
    ),
    'kiosko','insert','SERVER_RECORD_WINS'
  );

  SELECT * INTO STRICT v_duplicate_receipt
  FROM public.sync_receipts
  WHERE organization_id=v_org AND device_id='contract-device'
    AND client_mutation_id=v_operation_id;
  IF v_duplicate_receipt.outcome IS DISTINCT FROM 'rejected'
     OR v_duplicate_receipt.error_code IS DISTINCT FROM 'DUPLICATE_TRANSACTION_ID_FRAUD'
     OR v_duplicate_receipt.server_payload->>'fraud_flag' IS DISTINCT FROM 'true'
     OR v_duplicate_receipt.server_payload->>'count_for_balances' IS DISTINCT FROM 'false'
     OR v_duplicate_receipt.server_payload->>'provider_code' IS DISTINCT FROM 'orange_money'
     OR v_duplicate_receipt.server_payload->>'transaction_id' IS DISTINCT FROM v_transaction_id THEN
    RAISE EXCEPTION 'Duplicate receipt was not rewritten as an excluded fraud event: %',to_jsonb(v_duplicate_receipt);
  END IF;

  SELECT * INTO STRICT v_alert
  FROM public.kiosko_sms_duplicate_fraud_alerts
  WHERE organization_id=v_org AND outlet_id=v_outlet_a
    AND duplicate_device_id='contract-device'
    AND duplicate_operation_id=v_operation_id;
  IF v_alert.provider_code IS DISTINCT FROM 'orange_money'
     OR v_alert.provider_transaction_id IS DISTINCT FROM v_transaction_id
     OR v_alert.first_sync_document_id IS DISTINCT FROM v_first_a
     OR v_alert.status IS DISTINCT FROM 'open' THEN
    RAISE EXCEPTION 'Fraud alert does not retain the expected sanitized transaction identity';
  END IF;

  -- The Edge Function reads the persisted receipt status, not the RPC's stale local result.
  IF NOT EXISTS (
    SELECT 1 FROM public.kiosko_sms_duplicate_receipt_status(
      v_org,'contract-device',ARRAY[v_operation_id]
    ) AS s
    WHERE s.client_mutation_id=v_operation_id
      AND s.outcome='rejected'
      AND s.error_code='DUPLICATE_TRANSACTION_ID_FRAUD'
  ) THEN
    RAISE EXCEPTION 'Persisted receipt status RPC did not expose the trigger decision';
  END IF;

  -- Replaying the same device + operation UUID must remain idempotent.
  INSERT INTO public.sync_receipts(
    organization_id,outlet_id,device_id,client_mutation_id,entity_type,entity_id,
    outcome,server_payload,app_key,operation_type,error_code
  ) VALUES (
    v_org,v_outlet_a,'contract-device',v_operation_id,'sms_transaction',v_first_a::text,
    'conflict',
    jsonb_build_object(
      'operation_id',v_operation_id,
      'outcome','conflict',
      'error_code','SERVER_RECORD_WINS',
      'server_payload',jsonb_build_object(
        'id',v_first_a,
        'payload',jsonb_build_object(
          'provider_code','orange_money',
          'transaction_id',v_transaction_id
        )
      )
    ),
    'kiosko','insert','SERVER_RECORD_WINS'
  ) ON CONFLICT DO NOTHING;

  SELECT count(*) INTO v_alert_count
  FROM public.kiosko_sms_duplicate_fraud_alerts
  WHERE organization_id=v_org AND outlet_id=v_outlet_a
    AND duplicate_device_id='contract-device'
    AND duplicate_operation_id=v_operation_id;
  IF v_alert_count <> 1 THEN
    RAISE EXCEPTION 'Technical retry created a second fraud alert';
  END IF;

  -- A conflict for another entity type must not be mislabeled as SMS fraud.
  INSERT INTO public.sync_receipts(
    organization_id,outlet_id,device_id,client_mutation_id,entity_type,entity_id,
    outcome,server_payload,app_key,operation_type,error_code
  ) VALUES (
    v_org,v_outlet_a,'contract-device',v_generic_operation_id,'ordinary_record',v_first_a::text,
    'conflict',
    jsonb_build_object('outcome','conflict','error_code','SERVER_RECORD_WINS'),
    'kiosko','insert','SERVER_RECORD_WINS'
  );
  SELECT * INTO STRICT v_receipt
  FROM public.sync_receipts
  WHERE organization_id=v_org AND device_id='contract-device'
    AND client_mutation_id=v_generic_operation_id;
  IF v_receipt.outcome IS DISTINCT FROM 'conflict'
     OR v_receipt.error_code IS DISTINCT FROM 'SERVER_RECORD_WINS' THEN
    RAISE EXCEPTION 'Non-SMS conflict was incorrectly changed by the SMS fraud trigger';
  END IF;

  SELECT count(*) INTO v_alert_count
  FROM public.kiosko_sms_duplicate_fraud_alerts
  WHERE organization_id=v_org;
  IF v_alert_count <> 1 THEN
    RAISE EXCEPTION 'Non-SMS event created an SMS fraud alert';
  END IF;

  -- Neither stored alert metadata nor the receipt may contain a raw SMS, PIN or OTP.
  IF v_duplicate_receipt.server_payload::text ~* '(raw.?sms|sms.?body|pin|otp)'
     OR v_alert.metadata::text ~* '(raw.?sms|sms.?body|pin|otp)' THEN
    RAISE EXCEPTION 'Sensitive SMS content was persisted by the fraud path';
  END IF;

  -- Remove only this test's fixtures; all unrelated data remains untouched.
  DELETE FROM public.kiosko_sms_duplicate_fraud_alerts WHERE organization_id=v_org;
  DELETE FROM public.sync_receipts WHERE organization_id=v_org;
  DELETE FROM public.sync_documents WHERE organization_id=v_org AND app_key='kiosko';
  DELETE FROM public.outlets WHERE organization_id=v_org;
  DELETE FROM public.organizations WHERE id=v_org;
END $$;

SELECT extensions.ok(true, 'Kiosko duplicate SMS behavior, outlet isolation and idempotency pass');
SELECT * FROM extensions.finish();
