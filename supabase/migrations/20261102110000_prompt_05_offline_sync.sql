-- Kiosko Prompt 0.5 — durable offline sync, idempotency, server-first conflict policy.
-- PREPARED ONLY. Requires Prompt 0.2 + 0.3 + 0.4 migrations on local PostgreSQL.
BEGIN;

GRANT USAGE ON SCHEMA private TO service_role;

-- Extend the pre-existing receipt table instead of creating a second idempotency ledger.
ALTER TABLE public.sync_receipts
  ADD COLUMN IF NOT EXISTS outlet_id uuid,
  ADD COLUMN IF NOT EXISTS app_key public.kiosko_app_key,
  ADD COLUMN IF NOT EXISTS operation_type text,
  ADD COLUMN IF NOT EXISTS actor_user_id uuid REFERENCES public.users(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS server_version bigint,
  ADD COLUMN IF NOT EXISTS error_code text,
  ADD COLUMN IF NOT EXISTS processed_at timestamptz;

CREATE UNIQUE INDEX IF NOT EXISTS sync_receipts_device_operation_unique
  ON public.sync_receipts(organization_id,device_id,client_mutation_id);
CREATE INDEX IF NOT EXISTS sync_receipts_org_app_received_idx
  ON public.sync_receipts(organization_id,app_key,received_at DESC);

-- A partitioned envelope is the common synchronization target until each product
-- prompt introduces its typed domain tables and adapters. Each product has its
-- own physical partition; payloads remain versioned JSON, not untyped DB columns.
CREATE TABLE IF NOT EXISTS public.sync_documents (
  app_key public.kiosko_app_key NOT NULL,
  id uuid NOT NULL,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  outlet_id uuid,
  outlet_scope_id uuid GENERATED ALWAYS AS
    (COALESCE(outlet_id,'00000000-0000-0000-0000-000000000000'::uuid)) STORED,
  entity_type text NOT NULL,
  entity_key text NOT NULL,
  payload jsonb NOT NULL DEFAULT '{}'::jsonb,
  server_version bigint NOT NULL DEFAULT 1 CHECK (server_version > 0),
  server_created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  server_updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  is_immutable boolean NOT NULL DEFAULT false,
  created_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  updated_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  deleted_at timestamptz,
  correction_of uuid,
  correction_reason text,
  PRIMARY KEY(app_key,id),
  CONSTRAINT sync_documents_entity_type_nonblank CHECK (length(trim(entity_type))>0),
  CONSTRAINT sync_documents_entity_key_nonblank CHECK (length(trim(entity_key))>0),
  CONSTRAINT sync_documents_correction_consistent CHECK (
    (correction_of IS NULL AND correction_reason IS NULL)
    OR (correction_of IS NOT NULL AND length(trim(coalesce(correction_reason,'')))>0)
  ),
  CONSTRAINT sync_documents_correction_target_fk FOREIGN KEY (app_key,correction_of)
    REFERENCES public.sync_documents(app_key,id) ON DELETE RESTRICT,
  CONSTRAINT sync_documents_outlet_same_org_fk FOREIGN KEY (organization_id,outlet_id)
    REFERENCES public.outlets(organization_id,id) ON DELETE RESTRICT,
  CONSTRAINT sync_documents_entity_unique UNIQUE
    (organization_id,app_key,outlet_scope_id,entity_type,entity_key)
) PARTITION BY LIST(app_key);

ALTER TABLE public.sync_documents ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.sync_documents FROM PUBLIC,anon,authenticated;

CREATE TABLE IF NOT EXISTS public.sync_documents_kiosko
  PARTITION OF public.sync_documents FOR VALUES IN ('kiosko');
CREATE TABLE IF NOT EXISTS public.sync_documents_bootik
  PARTITION OF public.sync_documents FOR VALUES IN ('bootik');
CREATE TABLE IF NOT EXISTS public.sync_documents_zipple
  PARTITION OF public.sync_documents FOR VALUES IN ('zipple');
CREATE TABLE IF NOT EXISTS public.sync_documents_naxa_services
  PARTITION OF public.sync_documents FOR VALUES IN ('naxa_services');
CREATE TABLE IF NOT EXISTS public.sync_documents_cotiz
  PARTITION OF public.sync_documents FOR VALUES IN ('cotiz');
CREATE TABLE IF NOT EXISTS public.sync_documents_loyable
  PARTITION OF public.sync_documents FOR VALUES IN ('loyable');
CREATE TABLE IF NOT EXISTS public.sync_documents_naxa_hotel
  PARTITION OF public.sync_documents FOR VALUES IN ('naxa_hotel');

ALTER TABLE public.sync_documents_kiosko ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_documents_bootik ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_documents_zipple ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_documents_naxa_services ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_documents_cotiz ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_documents_loyable ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_documents_naxa_hotel ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.sync_documents_kiosko,public.sync_documents_bootik,public.sync_documents_zipple,
  public.sync_documents_naxa_services,public.sync_documents_cotiz,public.sync_documents_loyable,
  public.sync_documents_naxa_hotel FROM PUBLIC,anon,authenticated;

GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE public.sync_documents TO service_role;
GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE
  public.sync_documents_kiosko,public.sync_documents_bootik,public.sync_documents_zipple,
  public.sync_documents_naxa_services,public.sync_documents_cotiz,
  public.sync_documents_loyable,public.sync_documents_naxa_hotel TO service_role;
REVOKE ALL ON TABLE public.sync_receipts FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE public.sync_receipts TO service_role;

CREATE OR REPLACE FUNCTION private.sync_payload_is_safe(p_payload jsonb)
RETURNS boolean LANGUAGE plpgsql IMMUTABLE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE
  v_item record;
  v_array_item jsonb;
  v_key text;
  v_type text;
BEGIN
  IF p_payload IS NULL THEN RETURN false; END IF;
  v_type := jsonb_typeof(p_payload);
  IF v_type = 'object' THEN
    FOR v_item IN SELECT key,value FROM jsonb_each(p_payload) LOOP
      v_key := lower(v_item.key);
      IF v_key ~ '(raw.?sms|sms.?body|(^|_)pin($|_)|(^|_)otp($|_)|password|access.?token|refresh.?token|service.?role|secret)' THEN
        RETURN false;
      END IF;
      IF NOT private.sync_payload_is_safe(v_item.value) THEN RETURN false; END IF;
    END LOOP;
  ELSIF v_type = 'array' THEN
    FOR v_array_item IN SELECT value FROM jsonb_array_elements(p_payload) LOOP
      IF NOT private.sync_payload_is_safe(v_array_item) THEN RETURN false; END IF;
    END LOOP;
  END IF;
  RETURN true;
END;
$$;
REVOKE ALL ON FUNCTION private.sync_payload_is_safe(jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.sync_payload_is_safe(jsonb) TO service_role;

CREATE OR REPLACE FUNCTION private.apply_sync_batch(
  p_actor_auth_user_id uuid,
  p_auth_session_id uuid,
  p_device_id text,
  p_organization_id uuid,
  p_outlet_id uuid,
  p_app_code text,
  p_operations jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
VOLATILE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_actor_id uuid;
  v_app public.kiosko_app_key;
  v_operation jsonb;
  v_operation_id uuid;
  v_entity_id uuid;
  v_entity_type text;
  v_entity_key text;
  v_operation_type text;
  v_payload jsonb;
  v_base_version bigint;
  v_immutable boolean;
  v_correction_of uuid;
  v_correction_reason text;
  v_receipt_id uuid;
  v_existing_receipt public.sync_receipts%ROWTYPE;
  v_document public.sync_documents%ROWTYPE;
  v_outcome text;
  v_error_code text;
  v_response jsonb;
  v_results jsonb := '[]'::jsonb;
  v_inserted_id uuid;
  v_count integer;
  v_before_payload jsonb;
BEGIN
  IF p_actor_auth_user_id IS NULL OR p_auth_session_id IS NULL
     OR NULLIF(trim(p_device_id),'') IS NULL OR p_organization_id IS NULL
     OR p_app_code IS NULL OR p_app_code NOT IN
       ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel') THEN
    RAISE EXCEPTION 'Invalid sync batch identity' USING ERRCODE='22023';
  END IF;
  IF p_operations IS NULL OR jsonb_typeof(p_operations)<>'array' THEN
    RAISE EXCEPTION 'Sync operations must be an array' USING ERRCODE='22023';
  END IF;
  v_count := jsonb_array_length(p_operations);
  IF v_count NOT BETWEEN 1 AND 50 THEN
    RAISE EXCEPTION 'Sync batch must contain 1 to 50 operations' USING ERRCODE='22023';
  END IF;
  v_app := p_app_code::public.kiosko_app_key;
  SELECT id INTO v_actor_id FROM public.users
    WHERE auth_user_id=p_actor_auth_user_id AND status='active' AND deleted_at IS NULL;
  IF v_actor_id IS NULL THEN RAISE EXCEPTION 'Application user is not provisioned' USING ERRCODE='42501'; END IF;
  IF EXISTS (SELECT 1 FROM public.account_security a WHERE a.user_id=v_actor_id AND a.must_change_password) THEN
    RAISE EXCEPTION 'Initial password change is required' USING ERRCODE='42501';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.devices d
    WHERE d.user_id=v_actor_id AND d.device_id=p_device_id AND d.app=v_app
      AND d.organization_id=p_organization_id AND d.outlet_id IS NOT DISTINCT FROM p_outlet_id
      AND d.auth_session_id=p_auth_session_id
      AND d.revoked_at IS NULL AND d.deleted_at IS NULL
  ) THEN RAISE EXCEPTION 'Device is revoked or not registered for this outlet/application' USING ERRCODE='42501'; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor_id AND ur.organization_id=p_organization_id AND ur.revoked_at IS NULL
      AND r.code IN ('owner','mother_account','org_admin','manager','operator')
      AND (ur.outlet_id IS NULL OR (p_outlet_id IS NOT NULL AND ur.outlet_id=p_outlet_id))
      AND (p_outlet_id IS NOT NULL OR r.code IN ('owner','mother_account','org_admin'))
  ) THEN RAISE EXCEPTION 'Write permission denied for scope' USING ERRCODE='42501'; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM public.subscriptions s
    JOIN public.client_apps ca ON ca.client_id=s.client_id AND ca.app=s.app AND ca.enabled
    WHERE s.organization_id=p_organization_id AND s.outlet_id IS NOT DISTINCT FROM p_outlet_id AND s.app=v_app
      AND private.subscription_access_allowed(s.id, now())
      AND s.deleted_at IS NULL
  ) THEN RAISE EXCEPTION 'Subscription does not permit synchronization' USING ERRCODE='42501'; END IF;

  FOR v_operation IN SELECT value FROM jsonb_array_elements(p_operations) LOOP
    v_operation_id := NULL;
    v_receipt_id := NULL;
    v_outcome := 'rejected';
    v_error_code := NULL;
    v_response := '{}'::jsonb;
    v_document := NULL;
    v_inserted_id := NULL;
    v_entity_type := NULL;
    v_operation_type := NULL;
    BEGIN
      v_operation_id := (v_operation->>'operation_id')::uuid;
      v_entity_id := (v_operation->>'entity_id')::uuid;
      v_entity_type := NULLIF(trim(v_operation->>'entity_type'),'');
      v_entity_key := NULLIF(trim(v_operation->>'entity_key'),'');
      v_operation_type := v_operation->>'operation_type';
      v_payload := COALESCE(v_operation->'payload','{}'::jsonb);
      v_base_version := NULLIF(v_operation->>'base_server_version','')::bigint;
      v_immutable := COALESCE((v_operation->>'immutable_source')::boolean,false)
        OR lower(coalesce(v_operation->>'entity_type','')) IN ('sms_transaction','sms_import','sms_ledger_entry');
      v_correction_of := NULLIF(v_operation->>'correction_of','')::uuid;
      v_correction_reason := NULLIF(trim(v_operation->>'correction_reason'),'');
      IF v_operation_id IS NULL OR v_entity_id IS NULL OR v_entity_type IS NULL OR v_entity_key IS NULL
         OR v_operation_type NOT IN ('insert','update','delete','append_correction')
         OR NOT private.sync_payload_is_safe(v_payload) THEN
        RAISE EXCEPTION 'Invalid or sensitive operation payload' USING ERRCODE='22023';
      END IF;
      IF v_operation_type='append_correction' AND (v_correction_of IS NULL OR v_correction_reason IS NULL) THEN
        RAISE EXCEPTION 'Correction reason is required' USING ERRCODE='22023';
      END IF;
      IF v_operation_type<>'append_correction' AND (v_correction_of IS NOT NULL OR v_correction_reason IS NOT NULL) THEN
        RAISE EXCEPTION 'Correction fields are not valid for this operation' USING ERRCODE='22023';
      END IF;

      SELECT * INTO v_existing_receipt FROM public.sync_receipts
        WHERE organization_id=p_organization_id AND device_id=p_device_id
          AND client_mutation_id=v_operation_id;
      IF FOUND THEN
        v_response := v_existing_receipt.server_payload;
        v_response := v_response || jsonb_build_object('outcome',v_existing_receipt.outcome,
          'operation_id',v_operation_id,'receipt_id',v_existing_receipt.id,'received_at',v_existing_receipt.received_at);
        v_results := v_results || jsonb_build_array(v_response);
        CONTINUE;
      END IF;

      IF v_operation_type='insert' THEN
        INSERT INTO public.sync_documents(app_key,id,organization_id,outlet_id,entity_type,entity_key,
          payload,server_version,is_immutable,created_by,updated_by)
        VALUES(v_app,v_entity_id,p_organization_id,p_outlet_id,v_entity_type,v_entity_key,v_payload,1,v_immutable,v_actor_id,v_actor_id)
        ON CONFLICT (organization_id,app_key,outlet_scope_id,entity_type,entity_key) DO NOTHING
        RETURNING id INTO v_inserted_id;
        IF v_inserted_id IS NOT NULL THEN
          SELECT * INTO v_document FROM public.sync_documents WHERE app_key=v_app AND id=v_inserted_id;
          v_outcome := 'accepted';
        ELSE
          SELECT * INTO v_document FROM public.sync_documents
            WHERE organization_id=p_organization_id AND app_key=v_app
              AND outlet_scope_id=COALESCE(p_outlet_id,'00000000-0000-0000-0000-000000000000'::uuid)
              AND entity_type=v_entity_type AND entity_key=v_entity_key FOR UPDATE;
          v_outcome := 'conflict';
          v_error_code := 'SERVER_RECORD_WINS';
        END IF;
      ELSIF v_operation_type IN ('update','delete') THEN
        SELECT * INTO v_document FROM public.sync_documents
          WHERE organization_id=p_organization_id AND app_key=v_app AND outlet_id IS NOT DISTINCT FROM p_outlet_id
            AND entity_type=v_entity_type AND entity_key=v_entity_key FOR UPDATE;
        IF NOT FOUND THEN RAISE EXCEPTION 'Server record not found' USING ERRCODE='P0002'; END IF;
        IF v_document.is_immutable THEN RAISE EXCEPTION 'Immutable source record' USING ERRCODE='42501'; END IF;
        IF v_base_version IS NULL OR v_base_version<>v_document.server_version THEN
          v_outcome := 'conflict'; v_error_code := 'STALE_BASE_VERSION';
        ELSE
          UPDATE public.sync_documents SET
            payload=CASE WHEN v_operation_type='delete' THEN payload ELSE v_payload END,
            deleted_at=CASE WHEN v_operation_type='delete' THEN clock_timestamp() ELSE deleted_at END,
            server_version=server_version+1,server_updated_at=clock_timestamp(),updated_by=v_actor_id
          WHERE app_key=v_app AND id=v_document.id RETURNING * INTO v_document;
          v_outcome := 'accepted';
        END IF;
      ELSE
        SELECT * INTO v_document FROM public.sync_documents
          WHERE organization_id=p_organization_id AND app_key=v_app AND outlet_id IS NOT DISTINCT FROM p_outlet_id
            AND id=v_correction_of FOR UPDATE;
        IF NOT FOUND OR NOT v_document.is_immutable THEN
          RAISE EXCEPTION 'Correction target must be an immutable source record' USING ERRCODE='22023';
        END IF;
        v_before_payload := v_document.payload;
        INSERT INTO public.sync_documents(app_key,id,organization_id,outlet_id,entity_type,entity_key,
          payload,server_version,correction_of,correction_reason,created_by,updated_by)
        VALUES(v_app,v_entity_id,p_organization_id,p_outlet_id,'correction',v_operation_id::text,
          jsonb_build_object('before',v_before_payload,'after',v_payload),1,
          v_correction_of,v_correction_reason,v_actor_id,v_actor_id)
        RETURNING * INTO v_document;
        INSERT INTO public.audit_log(actor_user_id,organization_id,action,entity_table,entity_id,metadata)
        VALUES(v_actor_id,p_organization_id,'sync.immutable_source.corrected','sync_documents',v_document.id::text,
          jsonb_build_object('source_id',v_correction_of,'reason',v_correction_reason,
            'before',v_before_payload,'after',v_payload,'app_code',v_app::text));
        v_outcome := 'accepted';
      END IF;

      v_response := jsonb_build_object(
        'operation_id',v_operation_id,'outcome',v_outcome,'error_code',v_error_code,
        'server_record_id',v_document.id,'server_version',v_document.server_version,
        'server_created_at',v_document.server_created_at,'server_payload',to_jsonb(v_document)
      );
    EXCEPTION WHEN OTHERS THEN
      v_document := NULL;
      v_outcome := 'rejected';
      v_error_code := CASE WHEN SQLSTATE IN ('22023','42501','P0002') THEN SQLSTATE ELSE 'SYNC_OPERATION_FAILED' END;
      v_response := jsonb_build_object('operation_id',v_operation_id,'outcome',v_outcome,'error_code',v_error_code);
    END;

    IF v_operation_id IS NULL THEN
      v_results := v_results || jsonb_build_array(jsonb_build_object('operation_id',NULL,'outcome','rejected','error_code','22023'));
      CONTINUE;
    END IF;

    INSERT INTO public.sync_receipts(
      organization_id,outlet_id,device_id,client_mutation_id,entity_type,entity_id,
      outcome,server_payload,app_key,operation_type,actor_user_id,server_version,error_code,processed_at
    ) VALUES (
      p_organization_id,p_outlet_id,p_device_id,v_operation_id,COALESCE(v_entity_type,'unknown'),
      v_document.id::text,v_outcome,v_response,v_app,COALESCE(v_operation_type,'unknown'),
      v_actor_id,v_document.server_version,v_error_code,clock_timestamp()
    ) ON CONFLICT DO NOTHING
      RETURNING id INTO v_receipt_id;
    IF v_receipt_id IS NULL THEN
      SELECT id,server_payload,outcome,received_at INTO v_existing_receipt FROM public.sync_receipts
        WHERE organization_id=p_organization_id AND device_id=p_device_id
          AND client_mutation_id=v_operation_id;
      IF NOT FOUND THEN RAISE EXCEPTION 'Idempotency receipt conflict could not be resolved' USING ERRCODE='40001'; END IF;
      v_response := v_existing_receipt.server_payload || jsonb_build_object(
        'operation_id',v_operation_id,'outcome',v_existing_receipt.outcome,
        'receipt_id',v_existing_receipt.id,'received_at',v_existing_receipt.received_at
      );
    ELSE
      v_response := v_response || jsonb_build_object('receipt_id',v_receipt_id);
    END IF;
    v_results := v_results || jsonb_build_array(v_response);
  END LOOP;
  RETURN jsonb_build_object('server_time',clock_timestamp(),'results',v_results);
END;
$$;
REVOKE ALL ON FUNCTION private.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb) TO service_role;

CREATE OR REPLACE FUNCTION public.apply_sync_batch(
  p_actor_auth_user_id uuid,p_auth_session_id uuid,p_device_id text,p_organization_id uuid,
  p_outlet_id uuid,p_app_code text,p_operations jsonb
)
RETURNS jsonb LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.apply_sync_batch($1,$2,$3,$4,$5,$6,$7); $$;
REVOKE ALL ON FUNCTION public.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb) TO service_role;

COMMENT ON TABLE public.sync_documents IS 'Server canonical envelopes; first server-committed insert wins for a stable entity key. Typed product tables are added by the individual product prompts.';
COMMENT ON COLUMN public.sync_documents.server_created_at IS 'Server timestamp; the client device timestamp is never used to choose a conflict winner.';
COMMENT ON TABLE public.sync_receipts IS 'Idempotency receipts keyed by organization + device + client operation UUID.';
COMMENT ON FUNCTION public.apply_sync_batch(uuid,uuid,text,uuid,uuid,text,jsonb) IS 'Transactional batches of at most 50 operations; replays return the original receipt, stale writes are conflicts, immutable source records accept append-only corrections only.';

COMMIT;
