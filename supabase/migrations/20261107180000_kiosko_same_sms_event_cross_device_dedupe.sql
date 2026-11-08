-- Kiosko Prompt 1.5 — same immutable SMS event replayed by another device is idempotent,
-- while a distinct event reusing the provider transaction ID remains a fraud signal.
-- PREPARED ONLY. Apply after 20261104100000_kiosko_sms_duplicate_fraud.sql on disposable local PostgreSQL.

BEGIN;

CREATE OR REPLACE FUNCTION private.flag_duplicate_kiosko_sms_transaction()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_source_payload jsonb;
  v_provider_code text;
  v_transaction_id text;
  v_first_document_id uuid;
BEGIN
  IF NEW.app_key IS DISTINCT FROM 'kiosko'
     OR NEW.entity_type IS DISTINCT FROM 'sms_transaction'
     OR NEW.operation_type IS DISTINCT FROM 'insert'
     OR NEW.outcome IS DISTINCT FROM 'conflict'
     OR NEW.error_code IS DISTINCT FROM 'SERVER_RECORD_WINS' THEN
    RETURN NEW;
  END IF;

  v_source_payload := COALESCE(NEW.server_payload #> '{server_payload,payload}', '{}'::jsonb);
  v_provider_code := lower(trim(COALESCE(v_source_payload->>'provider_code', '')));
  v_transaction_id := upper(trim(COALESCE(v_source_payload->>'transaction_id', '')));

  IF v_provider_code !~ '^[a-z0-9][a-z0-9_-]{1,63}$'
     OR v_transaction_id !~ '^[A-Z0-9][A-Z0-9._-]{2,119}$' THEN
    RAISE EXCEPTION 'DUPLICATE_SMS_IDENTITY_MISSING_FROM_CANONICAL_RECORD' USING ERRCODE = '22023';
  END IF;

  v_first_document_id := CASE
    WHEN NEW.entity_id ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
      THEN NEW.entity_id::uuid
    ELSE NULL
  END;

  -- The device-independent SMS event fingerprint is the immutable document UUID.
  -- Replayed import/sync from another phone is the same event, not a second transaction.
  IF v_first_document_id IS NOT NULL AND NEW.client_mutation_id=v_first_document_id THEN
    NEW.outcome := 'accepted';
    NEW.error_code := NULL;
    NEW.server_payload := COALESCE(NEW.server_payload, '{}'::jsonb) || jsonb_build_object(
      'outcome', 'accepted',
      'error_code', NULL,
      'duplicate_event_replay', true,
      'fraud_flag', false,
      'count_for_balances', false
    );
    RETURN NEW;
  END IF;

  -- Different event UUID with the same provider transaction ID remains fraud.
  INSERT INTO public.kiosko_sms_duplicate_fraud_alerts (
    organization_id, outlet_id, provider_code, provider_transaction_id,
    first_sync_document_id, duplicate_device_id, duplicate_operation_id,
    metadata
  ) VALUES (
    NEW.organization_id, NEW.outlet_id, v_provider_code, v_transaction_id,
    v_first_document_id, NEW.device_id, NEW.client_mutation_id,
    jsonb_build_object('first_sync_document_id', v_first_document_id)
  )
  ON CONFLICT (
    organization_id, outlet_scope_id, duplicate_device_id, duplicate_operation_id
  ) DO NOTHING;

  NEW.outcome := 'rejected';
  NEW.error_code := 'DUPLICATE_TRANSACTION_ID_FRAUD';
  NEW.server_payload := COALESCE(NEW.server_payload, '{}'::jsonb) || jsonb_build_object(
    'outcome', 'rejected',
    'error_code', 'DUPLICATE_TRANSACTION_ID_FRAUD',
    'fraud_flag', true,
    'fraud_code', 'DUPLICATE_TRANSACTION_ID',
    'provider_code', v_provider_code,
    'transaction_id', v_transaction_id,
    'count_for_balances', false
  );
  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.flag_duplicate_kiosko_sms_transaction() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.flag_duplicate_kiosko_sms_transaction() TO service_role;

COMMENT ON FUNCTION private.flag_duplicate_kiosko_sms_transaction() IS
  'Same stable SMS event replayed by another registered device is accepted idempotently; a different immutable event reusing the provider transaction ID is rejected as fraud.';


-- No-ID service SMS stay outside the financial ledger, but their sanitized review records
-- must also replay idempotently between devices (their operation/document UUID is stable).
CREATE OR REPLACE FUNCTION private.accept_same_kiosko_sms_review_replay()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NEW.app_key IS DISTINCT FROM 'kiosko'
     OR NEW.entity_type IS DISTINCT FROM 'sms_event_review'
     OR NEW.operation_type IS DISTINCT FROM 'insert'
     OR NEW.outcome IS DISTINCT FROM 'conflict'
     OR NEW.error_code IS DISTINCT FROM 'SERVER_RECORD_WINS' THEN
    RETURN NEW;
  END IF;

  IF NEW.entity_id ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}'

     AND NEW.client_mutation_id=NEW.entity_id::uuid THEN
    NEW.outcome := 'accepted';
    NEW.error_code := NULL;
    NEW.server_payload := COALESCE(NEW.server_payload, '{}'::jsonb) || jsonb_build_object(
      'outcome', 'accepted',
      'error_code', NULL,
      'duplicate_event_replay', true,
      'fraud_flag', false,
      'count_for_balances', false
    );
  END IF;
  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.accept_same_kiosko_sms_review_replay() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.accept_same_kiosko_sms_review_replay() TO service_role;

DROP TRIGGER IF EXISTS sync_receipts_same_kiosko_sms_review_replay ON public.sync_receipts;
CREATE TRIGGER sync_receipts_same_kiosko_sms_review_replay
  BEFORE INSERT ON public.sync_receipts
  FOR EACH ROW
  EXECUTE FUNCTION private.accept_same_kiosko_sms_review_replay();

COMMIT;
