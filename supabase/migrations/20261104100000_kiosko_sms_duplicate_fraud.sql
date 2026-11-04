-- Kiosko — duplicate Orange Money transaction IDs are fraud signals, never balance entries.
-- Additive migration after Prompt 0.5. Raw SMS bodies, PINs and OTPs are never stored.
BEGIN;

CREATE TABLE public.kiosko_sms_duplicate_fraud_alerts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  outlet_id uuid,
  outlet_scope_id uuid GENERATED ALWAYS AS
    (COALESCE(outlet_id, '00000000-0000-0000-0000-000000000000'::uuid)) STORED,
  provider_code text NOT NULL,
  provider_transaction_id text NOT NULL,
  first_sync_document_id uuid,
  duplicate_device_id text NOT NULL,
  duplicate_operation_id uuid NOT NULL,
  fraud_code text NOT NULL DEFAULT 'DUPLICATE_TRANSACTION_ID'
    CHECK (fraud_code = 'DUPLICATE_TRANSACTION_ID'),
  status text NOT NULL DEFAULT 'open'
    CHECK (status IN ('open','reviewed','dismissed')),
  detected_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  CONSTRAINT kiosko_sms_duplicate_provider_format
    CHECK (provider_code ~ '^[a-z0-9][a-z0-9_-]{1,63}$'),
  CONSTRAINT kiosko_sms_duplicate_transaction_id_nonblank
    CHECK (provider_transaction_id ~ '^[A-Z0-9][A-Z0-9._-]{2,119}$'),
  CONSTRAINT kiosko_sms_duplicate_device_nonblank
    CHECK (length(trim(duplicate_device_id)) > 0),
  CONSTRAINT kiosko_sms_duplicate_outlet_scope_fk
    FOREIGN KEY (organization_id, outlet_id)
    REFERENCES public.outlets(organization_id, id) ON DELETE RESTRICT,
  CONSTRAINT kiosko_sms_duplicate_event_unique
    UNIQUE (organization_id, outlet_scope_id, duplicate_device_id, duplicate_operation_id)
);

CREATE INDEX kiosko_sms_duplicate_alerts_queue_idx
  ON public.kiosko_sms_duplicate_fraud_alerts(organization_id, outlet_scope_id, detected_at DESC)
  WHERE status = 'open';

ALTER TABLE public.kiosko_sms_duplicate_fraud_alerts ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.kiosko_sms_duplicate_fraud_alerts FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE ON TABLE public.kiosko_sms_duplicate_fraud_alerts TO service_role;

CREATE OR REPLACE FUNCTION private.validate_kiosko_sms_transaction_identity()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_provider_code text;
  v_transaction_id text;
  v_expected_entity_key text;
BEGIN
  IF NEW.app_key IS DISTINCT FROM 'kiosko' OR NEW.entity_type IS DISTINCT FROM 'sms_transaction' THEN
    RETURN NEW;
  END IF;

  IF jsonb_typeof(NEW.payload) <> 'object' THEN
    RAISE EXCEPTION 'INVALID_SMS_TRANSACTION_PAYLOAD' USING ERRCODE = '22023';
  END IF;

  v_provider_code := lower(trim(COALESCE(NEW.payload->>'provider_code', '')));
  v_transaction_id := upper(trim(COALESCE(NEW.payload->>'transaction_id', '')));

  IF v_provider_code !~ '^[a-z0-9][a-z0-9_-]{1,63}$'
     OR v_transaction_id !~ '^[A-Z0-9][A-Z0-9._-]{2,119}$' THEN
    RAISE EXCEPTION 'INVALID_SMS_TRANSACTION_IDENTITY' USING ERRCODE = '22023';
  END IF;

  v_expected_entity_key := 'sms:' || v_provider_code || ':' || v_transaction_id;
  IF NEW.entity_key <> v_expected_entity_key THEN
    RAISE EXCEPTION 'SMS_TRANSACTION_ENTITY_KEY_MISMATCH' USING ERRCODE = '22023';
  END IF;

  NEW.payload := jsonb_set(
    jsonb_set(NEW.payload, '{provider_code}', to_jsonb(v_provider_code), true),
    '{transaction_id}', to_jsonb(v_transaction_id), true
  );
  NEW.is_immutable := true;
  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.validate_kiosko_sms_transaction_identity() FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.validate_kiosko_sms_transaction_identity() TO service_role;

CREATE TRIGGER kiosko_sms_transaction_identity_guard
  BEFORE INSERT ON public.sync_documents
  FOR EACH ROW
  EXECUTE FUNCTION private.validate_kiosko_sms_transaction_identity();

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

CREATE TRIGGER sync_receipts_duplicate_sms_fraud
  BEFORE INSERT ON public.sync_receipts
  FOR EACH ROW
  EXECUTE FUNCTION private.flag_duplicate_kiosko_sms_transaction();

COMMENT ON TABLE public.kiosko_sms_duplicate_fraud_alerts IS
  'Server-side fraud alerts for a second Kiosko SMS carrying an already-seen provider transaction ID. Duplicate imports are rejected and never balance-eligible.';
COMMENT ON COLUMN public.kiosko_sms_duplicate_fraud_alerts.provider_transaction_id IS
  'Normalized provider transaction identifier; no raw SMS body, PIN or OTP is retained.';
COMMENT ON FUNCTION private.validate_kiosko_sms_transaction_identity() IS
  'Enforces a canonical SMS transaction entity key based on provider_code and transaction_id so duplicate IDs cannot bypass the unique sync_documents key.';
COMMENT ON FUNCTION private.flag_duplicate_kiosko_sms_transaction() IS
  'Converts a duplicate immutable sms_transaction insert conflict into a rejected fraud receipt and persists a sanitized fraud alert.';


-- Read back the persisted trigger result for SMS operations. The batch RPC
-- constructs its JSON result before BEFORE INSERT triggers rewrite sync_receipts,
-- so the Edge Function must consult this canonical receipt rather than infer
-- fraud from a generic SERVER_RECORD_WINS conflict.
CREATE OR REPLACE FUNCTION public.kiosko_sms_duplicate_receipt_status(
  p_organization_id uuid,
  p_device_id text,
  p_operation_ids uuid[]
)
RETURNS TABLE (client_mutation_id uuid, outcome text, error_code text)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT r.client_mutation_id, r.outcome, r.error_code
  FROM public.sync_receipts AS r
  WHERE r.organization_id = p_organization_id
    AND r.device_id = p_device_id
    AND r.client_mutation_id = ANY(COALESCE(p_operation_ids, ARRAY[]::uuid[]));
$$;

REVOKE ALL ON FUNCTION public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])
  FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[])
  TO service_role;

COMMENT ON FUNCTION public.kiosko_sms_duplicate_receipt_status(uuid,text,uuid[]) IS
  'Returns only persisted idempotency receipt status for supplied Kiosko SMS operation IDs; callable by service_role only.';

COMMIT;
