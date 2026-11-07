-- Kiosko Prompt 1.5 — cross-device replay is idempotent, distinct event ID reuse is fraud.
-- Run ONLY after 20261104100000_kiosko_sms_duplicate_fraud.sql and
-- 20261107180000_kiosko_same_sms_event_cross_device_dedupe.sql on disposable local PostgreSQL.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  definition text;
BEGIN
  SELECT pg_get_functiondef('private.flag_duplicate_kiosko_sms_transaction()'::regprocedure)
    INTO definition;

  IF position('NEW.client_mutation_id=v_first_document_id' IN definition)=0 THEN
    RAISE EXCEPTION 'Same stable SMS event UUID must be recognized across devices';
  END IF;
  IF position('duplicate_event_replay' IN definition)=0
     OR position('NEW.outcome := ''accepted''' IN definition)=0 THEN
    RAISE EXCEPTION 'Same event replay must be accepted idempotently';
  END IF;
  IF position('DUPLICATE_TRANSACTION_ID_FRAUD' IN definition)=0
     OR position('NEW.outcome := ''rejected''' IN definition)=0 THEN
    RAISE EXCEPTION 'A different event reusing the provider transaction ID must remain fraud';
  END IF;
  IF NOT has_function_privilege('service_role','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE')
     OR has_function_privilege('authenticated','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE')
     OR has_function_privilege('anon','private.flag_duplicate_kiosko_sms_transaction()','EXECUTE') THEN
    RAISE EXCEPTION 'Duplicate-fraud trigger function grants must remain server-only';
  END IF;
  RAISE NOTICE 'Kiosko Prompt 1.5 cross-device SMS dedupe contract: PASS';
END $$;

SELECT extensions.ok(true, 'Kiosko cross-device SMS event dedupe contract passes');
SELECT * FROM extensions.finish();
