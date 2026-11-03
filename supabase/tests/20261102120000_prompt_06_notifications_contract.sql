-- Run after migration 20261102120000_prompt_06_notifications.sql on a disposable local PostgreSQL database.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  item text;
BEGIN
  FOREACH item IN ARRAY ARRAY['notifications','notification_preferences','devices','notification_deliveries'] LOOP
    IF to_regclass(format('public.%I',item)) IS NULL THEN
      RAISE EXCEPTION 'Missing notification table public.%',item;
    END IF;
  END LOOP;

  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='devices' AND column_name='fcm_token_updated_at') THEN
    RAISE EXCEPTION 'FCM token timestamp missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='notification_preferences' AND column_name='quiet_hours_timezone') THEN
    RAISE EXCEPTION 'Quiet-hour timezone missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_class WHERE oid='public.notification_deliveries'::regclass AND relrowsecurity) THEN
    RAISE EXCEPTION 'Delivery table must have RLS enabled';
  END IF;
  IF has_table_privilege('anon','public.notification_deliveries','SELECT')
     OR has_table_privilege('authenticated','public.notification_deliveries','SELECT') THEN
    RAISE EXCEPTION 'Per-device delivery data must not be exposed to API roles';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname='notifications_global_event_unique')
     OR NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname='notifications_app_event_unique') THEN
    RAISE EXCEPTION 'Notification event anti-duplicate indexes missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='public' AND indexname='notification_deliveries_due_idx') THEN
    RAISE EXCEPTION 'Delivery retry index missing';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='public.notifications'::regclass AND tgname='notifications_queue_device_deliveries' AND NOT tgisinternal) THEN
    RAISE EXCEPTION 'Notification insert delivery trigger missing';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_proc
    WHERE oid='public.advance_notification_receipt(uuid,uuid,uuid,text)'::regprocedure
      AND prosecdef IS FALSE
  ) THEN
    RAISE EXCEPTION 'Receipt advancement must exist as SECURITY INVOKER';
  END IF;
  IF NOT has_function_privilege('service_role','public.advance_notification_receipt(uuid,uuid,uuid,text)','EXECUTE')
     OR has_function_privilege('anon','public.advance_notification_receipt(uuid,uuid,uuid,text)','EXECUTE')
     OR has_function_privilege('authenticated','public.advance_notification_receipt(uuid,uuid,uuid,text)','EXECUTE') THEN
    RAISE EXCEPTION 'Receipt advancement must be service_role-only';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_type t JOIN pg_enum e ON e.enumtypid=t.oid WHERE t.typname='kiosko_notification_status' AND e.enumlabel='action_done') THEN
    RAISE EXCEPTION 'Notification action status missing';
  END IF;
  RAISE NOTICE 'Prompt 0.6 notification contract: PASS';
END $$;

SELECT extensions.ok(true, 'Prompt 0.6 notifications contract passes');
SELECT * FROM extensions.finish();
