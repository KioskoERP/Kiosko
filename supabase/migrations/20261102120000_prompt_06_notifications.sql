-- Kiosko Prompt 0.6 — notification delivery, preferences and per-device receipts.
-- PREPARED ONLY. Apply after 0.2, 0.3, 0.4 and 0.5 on a disposable local database.
BEGIN;

ALTER TABLE public.devices
  ADD COLUMN IF NOT EXISTS fcm_token_updated_at timestamptz,
  ADD COLUMN IF NOT EXISTS notifications_enabled boolean NOT NULL DEFAULT true;

ALTER TABLE public.notification_preferences
  ADD COLUMN IF NOT EXISTS quiet_hours_timezone text NOT NULL DEFAULT 'Africa/Douala';

ALTER TABLE public.notifications
  ADD COLUMN IF NOT EXISTS category text NOT NULL DEFAULT 'information',
  ADD COLUMN IF NOT EXISTS is_critical boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS action_key text,
  ADD COLUMN IF NOT EXISTS action_payload jsonb NOT NULL DEFAULT '{}'::jsonb,
  ADD COLUMN IF NOT EXISTS rearm_sequence integer NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS last_error_code text,
  ADD CONSTRAINT notifications_category_allowed
    CHECK (category IN ('critical','operations','subscription','information','ai_coaching')),
  ADD CONSTRAINT notifications_rearm_nonnegative CHECK (rearm_sequence >= 0),
  ADD CONSTRAINT notifications_action_key_nonblank
    CHECK (action_key IS NULL OR length(trim(action_key)) > 0);
-- Prompt 0.2 already creates this constraint with a nonblank-only check.
-- Replace it so the canonical definition also enforces the event-key length limit.
ALTER TABLE public.notifications
  DROP CONSTRAINT IF EXISTS notifications_event_key_nonblank;
ALTER TABLE public.notifications
  ADD CONSTRAINT notifications_event_key_nonblank
    CHECK (length(trim(event_key)) BETWEEN 1 AND 200);

-- The 0.2 partial unique indexes are the durable event-level anti-duplication guard.
-- Recreate only if an older pre-release schema did not contain them.
CREATE UNIQUE INDEX IF NOT EXISTS notifications_global_event_unique
  ON public.notifications(recipient_user_id,event_key)
  WHERE app IS NULL AND deleted_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS notifications_app_event_unique
  ON public.notifications(recipient_user_id,app,event_key)
  WHERE app IS NOT NULL AND deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS public.notification_deliveries (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  notification_id uuid NOT NULL REFERENCES public.notifications(id) ON DELETE CASCADE,
  device_id uuid NOT NULL REFERENCES public.devices(id) ON DELETE CASCADE,
  recipient_user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  state text NOT NULL DEFAULT 'queued'
    CHECK (state IN ('queued','processing','sent','received','read','action_done','failed')),
  attempt_count integer NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
  next_attempt_at timestamptz,
  lease_until timestamptz,
  last_attempt_at timestamptz,
  sent_at timestamptz,
  received_at timestamptz,
  read_at timestamptz,
  action_done_at timestamptz,
  last_error_code text,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE(notification_id,device_id)
);
CREATE INDEX IF NOT EXISTS notification_deliveries_due_idx
  ON public.notification_deliveries(state,next_attempt_at,lease_until)
  WHERE state IN ('queued','processing');
CREATE INDEX IF NOT EXISTS notification_deliveries_recipient_idx
  ON public.notification_deliveries(recipient_user_id,created_at DESC);

-- Queue one delivery per registered device at notification creation. This makes
-- the scheduled dispatcher self-sufficient; callers do not need to pass IDs.
CREATE OR REPLACE FUNCTION private.queue_notification_deliveries()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = ''
AS $$
BEGIN
  INSERT INTO public.notification_deliveries (
    notification_id, device_id, recipient_user_id, state, next_attempt_at
  )
  SELECT NEW.id, d.id, d.user_id, 'queued', now()
  FROM public.devices AS d
  WHERE d.user_id = NEW.recipient_user_id
    AND d.fcm_token IS NOT NULL
    AND d.notifications_enabled IS TRUE
    AND d.revoked_at IS NULL
    AND d.deleted_at IS NULL
    AND (NEW.app IS NULL OR d.app = NEW.app)
  ON CONFLICT (notification_id, device_id) DO NOTHING;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.queue_notification_deliveries() FROM PUBLIC, anon, authenticated;
CREATE TRIGGER notifications_queue_device_deliveries
  AFTER INSERT ON public.notifications
  FOR EACH ROW EXECUTE FUNCTION private.queue_notification_deliveries();

ALTER TABLE public.notification_deliveries ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.notification_deliveries FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE public.notification_deliveries TO service_role;
GRANT SELECT,INSERT,UPDATE ON TABLE public.notifications TO service_role;
GRANT SELECT,UPDATE ON TABLE public.devices TO service_role;
GRANT SELECT,INSERT,UPDATE ON TABLE public.notification_preferences TO service_role;

-- Receipts can arrive concurrently from multiple Android callbacks. Keep both the
-- per-device delivery and the inbox status monotonic in one database transaction.
CREATE OR REPLACE FUNCTION public.advance_notification_receipt(
  p_notification_id uuid,
  p_device_id uuid,
  p_recipient_user_id uuid,
  p_state text
)
RETURNS boolean
LANGUAGE plpgsql
VOLATILE
SECURITY INVOKER
SET search_path = ''
AS $$
DECLARE
  v_now timestamptz := now();
  v_delivery_rows bigint := 0;
  v_notification_rows bigint := 0;
BEGIN
  IF p_state IS NULL OR p_state NOT IN ('received','read','action_done') THEN
    RAISE EXCEPTION 'Invalid notification receipt state';
  END IF;

  INSERT INTO public.notification_deliveries (
    notification_id, device_id, recipient_user_id, state,
    received_at, read_at, action_done_at, lease_until, next_attempt_at, updated_at
  ) VALUES (
    p_notification_id, p_device_id, p_recipient_user_id, p_state,
    CASE WHEN p_state IN ('received','read','action_done') THEN v_now END,
    CASE WHEN p_state IN ('read','action_done') THEN v_now END,
    CASE WHEN p_state = 'action_done' THEN v_now END,
    NULL, NULL, v_now
  )
  ON CONFLICT (notification_id, device_id) DO UPDATE SET
    state = EXCLUDED.state,
    received_at = COALESCE(public.notification_deliveries.received_at, EXCLUDED.received_at),
    read_at = COALESCE(public.notification_deliveries.read_at, EXCLUDED.read_at),
    action_done_at = COALESCE(public.notification_deliveries.action_done_at, EXCLUDED.action_done_at),
    lease_until = NULL,
    next_attempt_at = NULL,
    updated_at = v_now
  WHERE CASE public.notification_deliveries.state
      WHEN 'sent' THEN 1 WHEN 'received' THEN 2 WHEN 'read' THEN 3 WHEN 'action_done' THEN 4 ELSE 0 END
    < CASE EXCLUDED.state
      WHEN 'sent' THEN 1 WHEN 'received' THEN 2 WHEN 'read' THEN 3 WHEN 'action_done' THEN 4 ELSE 0 END;
  GET DIAGNOSTICS v_delivery_rows = ROW_COUNT;

  UPDATE public.notifications AS n
  SET status = p_state::public.kiosko_notification_status,
      received_at = CASE WHEN p_state IN ('received','read','action_done') THEN COALESCE(n.received_at, v_now) ELSE n.received_at END,
      read_at = CASE WHEN p_state IN ('read','action_done') THEN COALESCE(n.read_at, v_now) ELSE n.read_at END,
      action_done_at = CASE WHEN p_state = 'action_done' THEN COALESCE(n.action_done_at, v_now) ELSE n.action_done_at END,
      updated_at = v_now
  WHERE n.id = p_notification_id
    AND n.recipient_user_id = p_recipient_user_id
    AND CASE n.status::text
      WHEN 'created' THEN 0 WHEN 'sent' THEN 1 WHEN 'received' THEN 2 WHEN 'read' THEN 3 WHEN 'action_done' THEN 4 ELSE 0 END
      < CASE p_state WHEN 'received' THEN 2 WHEN 'read' THEN 3 WHEN 'action_done' THEN 4 ELSE 0 END;

  GET DIAGNOSTICS v_notification_rows = ROW_COUNT;
  RETURN v_delivery_rows > 0 OR v_notification_rows > 0;
END;
$$;
REVOKE ALL ON FUNCTION public.advance_notification_receipt(uuid,uuid,uuid,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.advance_notification_receipt(uuid,uuid,uuid,text) TO service_role;

CREATE OR REPLACE FUNCTION private.notification_event_key(
  p_metric_key text,
  p_rearm_sequence integer
)
RETURNS text
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
  SELECT 'threshold:' || p_metric_key || ':' || p_rearm_sequence::text;
$$;
REVOKE ALL ON FUNCTION private.notification_event_key(text,integer) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.notification_event_key(text,integer) TO service_role;

COMMENT ON TABLE public.notification_deliveries IS
  'Per-device FCM delivery state. Access is server-only; the notification inbox remains in public.notifications.';
COMMENT ON COLUMN public.notification_preferences.quiet_hours_timezone IS
  'IANA timezone used to interpret quiet_hours_start and quiet_hours_end.';
COMMENT ON COLUMN public.notifications.is_critical IS
  'Critical alerts bypass category preferences and quiet hours; ordinary notifications do not.';
COMMENT ON COLUMN public.notification_deliveries.lease_until IS
  'Atomic dispatcher lease. Expired processing rows can be safely reclaimed after worker interruption.';

COMMIT;
