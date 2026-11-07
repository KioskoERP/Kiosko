-- Kiosko Prompt 1.5 — rescue-device SMS recovery and owner notifications.
-- PREPARED ONLY. Apply after Prompt 0.4 (device provisioning), Prompt 0.5 (sync documents/receipts)
-- and Prompt 0.6 (notifications) on a disposable local PostgreSQL/Supabase database.
-- This migration is not applied to any remote or production database.

BEGIN;

ALTER TABLE public.devices
  ADD COLUMN IF NOT EXISTS last_sms_sync_at timestamptz;

CREATE INDEX IF NOT EXISTS devices_kiosko_sms_watermark_idx
  ON public.devices(organization_id, outlet_id, last_sms_sync_at DESC)
  WHERE app='kiosko' AND deleted_at IS NULL;

-- A first or second device must also alert the owner. A third device already causes the
-- existing registration RPC to create the replacement notice; skip the trigger notice
-- for that same transaction to avoid sending two device-change notifications.
CREATE OR REPLACE FUNCTION private.notify_kiosko_new_device_to_owner()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NEW.app::text <> 'kiosko' OR NEW.organization_id IS NULL OR NEW.outlet_id IS NULL
     OR NEW.revoked_at IS NOT NULL OR NEW.deleted_at IS NOT NULL THEN
    RETURN NEW;
  END IF;

  IF EXISTS (
    SELECT 1
    FROM public.devices d
    WHERE d.organization_id=NEW.organization_id
      AND d.outlet_id IS NOT DISTINCT FROM NEW.outlet_id
      AND d.device_id <> NEW.device_id
      AND d.revoked_reason='DEVICE_LIMIT_OLDEST_REVOKED'
      AND d.revoked_at=NEW.created_at
      AND d.deleted_at IS NULL
  ) THEN
    RETURN NEW;
  END IF;

  INSERT INTO public.notifications(
    recipient_user_id, app, event_key, title_key, body_key, payload, status, channel
  )
  SELECT DISTINCT
    ur.user_id,
    NEW.app,
    'device.new.registered.' || md5(NEW.device_id) || '.' || NEW.id::text,
    'device.new.title',
    'device.new.registered.body',
    jsonb_build_object(
      'outlet_id', NEW.outlet_id,
      'new_device_id', md5(NEW.device_id)
    ),
    'created'::public.kiosko_notification_status,
    'in_app'
  FROM public.user_roles ur
  JOIN public.roles r ON r.id=ur.role_id
  WHERE ur.organization_id=NEW.organization_id
    AND ur.revoked_at IS NULL
    AND ur.outlet_id IS NULL
    AND r.code IN ('owner','mother_account','org_admin');

  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.notify_kiosko_new_device_to_owner() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS kiosko_new_device_owner_notice ON public.devices;
CREATE TRIGGER kiosko_new_device_owner_notice
  AFTER INSERT ON public.devices
  FOR EACH ROW
  EXECUTE FUNCTION private.notify_kiosko_new_device_to_owner();

-- Record the maximum server-confirmed SMS received_at timestamp against the physical device
-- that submitted each immutable Kiosko SMS transaction. This is a server-side sync watermark,
-- not a client-provided cursor: it is advanced only after an accepted/conflicting receipt
-- has been committed for a persisted sms_transaction document.
CREATE OR REPLACE FUNCTION private.note_kiosko_sms_sync_watermark()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_received_at_epoch_ms text;
  v_received_at timestamptz;
BEGIN
  IF NEW.app_key::text <> 'kiosko'
     OR NEW.entity_type <> 'sms_transaction'
     OR NEW.outcome NOT IN ('accepted','conflict')
     OR NEW.outlet_id IS NULL THEN
    RETURN NEW;
  END IF;

  SELECT d.payload->>'received_at_epoch_ms'
    INTO v_received_at_epoch_ms
  FROM public.sync_documents_kiosko d
  WHERE d.id::text=NEW.entity_id
    AND d.organization_id=NEW.organization_id
    AND d.outlet_id=NEW.outlet_id
    AND d.entity_type='sms_transaction'
  LIMIT 1;

  IF v_received_at_epoch_ms IS NULL
     OR v_received_at_epoch_ms !~ '^[0-9]{1,16}$' THEN
    RETURN NEW;
  END IF;

  v_received_at := to_timestamp(v_received_at_epoch_ms::double precision / 1000.0);
  UPDATE public.devices
  SET last_sms_sync_at=GREATEST(COALESCE(last_sms_sync_at, '-infinity'::timestamptz), v_received_at)
  WHERE organization_id=NEW.organization_id
    AND outlet_id IS NOT DISTINCT FROM NEW.outlet_id
    AND device_id=NEW.device_id
    AND app='kiosko'
    AND revoked_at IS NULL
    AND deleted_at IS NULL;

  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private.note_kiosko_sms_sync_watermark() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS kiosko_sms_sync_watermark_from_receipt ON public.sync_receipts;
CREATE TRIGGER kiosko_sms_sync_watermark_from_receipt
  AFTER INSERT ON public.sync_receipts
  FOR EACH ROW
  EXECUTE FUNCTION private.note_kiosko_sms_sync_watermark();

-- The currently authenticated, registered device can read only the highest server cursor
-- for its own organization/outlet. The watermark intentionally includes previously revoked
-- devices so a replacement phone can recover from where the outlet last synchronized.
CREATE OR REPLACE FUNCTION private.kiosko_sms_import_watermark(
  p_device_id text,
  p_organization_id uuid,
  p_outlet_id uuid
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_user_id uuid;
  v_session_id uuid;
  v_resume_ms bigint;
BEGIN
  v_user_id := (SELECT private.current_user_record_id());
  v_session_id := NULLIF((SELECT auth.jwt()->>'session_id'),'')::uuid;

  IF v_user_id IS NULL OR v_session_id IS NULL
     OR NULLIF(trim(p_device_id),'') IS NULL
     OR p_organization_id IS NULL OR p_outlet_id IS NULL THEN
    RAISE EXCEPTION 'Active authenticated Kiosko device required' USING ERRCODE='42501';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.devices d
    WHERE d.user_id=v_user_id
      AND d.device_id=p_device_id
      AND d.organization_id=p_organization_id
      AND d.outlet_id=p_outlet_id
      AND d.app='kiosko'
      AND d.auth_session_id=v_session_id
      AND d.revoked_at IS NULL
      AND d.deleted_at IS NULL
  ) THEN
    RAISE EXCEPTION 'Device is not registered for this Kiosko outlet/session' USING ERRCODE='42501';
  END IF;

  SELECT COALESCE(
    (EXTRACT(EPOCH FROM MAX(d.last_sms_sync_at)) * 1000)::bigint,
    0
  )
  INTO v_resume_ms
  FROM public.devices d
  WHERE d.organization_id=p_organization_id
    AND d.outlet_id=p_outlet_id
    AND d.app='kiosko'
    AND d.deleted_at IS NULL;

  RETURN jsonb_build_object(
    'resume_sms_since_epoch_ms', COALESCE(v_resume_ms,0),
    'server_time', clock_timestamp()
  );
END;
$$;

REVOKE ALL ON FUNCTION private.kiosko_sms_import_watermark(text,uuid,uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.kiosko_sms_import_watermark(text,uuid,uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.kiosko_sms_import_watermark(
  p_device_id text,
  p_organization_id uuid,
  p_outlet_id uuid
)
RETURNS jsonb
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT private.kiosko_sms_import_watermark($1,$2,$3);
$$;

REVOKE ALL ON FUNCTION public.kiosko_sms_import_watermark(text,uuid,uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.kiosko_sms_import_watermark(text,uuid,uuid) TO authenticated;

COMMENT ON COLUMN public.devices.last_sms_sync_at IS
  'Highest server-confirmed received_at timestamp for a Kiosko SMS transaction synchronized by this physical device.';
COMMENT ON FUNCTION public.kiosko_sms_import_watermark(text,uuid,uuid) IS
  'Returns the last server-confirmed SMS cursor for the authenticated device outlet; clients import with an overlap window.';

COMMIT;
