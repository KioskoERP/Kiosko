-- Prompt 0.10 — admin console support. PREPARED ONLY; apply after Prompt 0.8 in local PG first.
BEGIN;

ALTER TABLE public.payments
  ADD COLUMN IF NOT EXISTS recognition_status text NOT NULL DEFAULT 'unrecognized';
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='payments_recognition_status_check') THEN
    ALTER TABLE public.payments ADD CONSTRAINT payments_recognition_status_check
      CHECK (recognition_status IN ('recognized','unrecognized','ambiguous'));
  END IF;
END $$;
CREATE INDEX IF NOT EXISTS payments_admin_queue_idx
  ON public.payments(recognition_status, received_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS public.network_catalog (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  display_name text NOT NULL,
  enabled boolean NOT NULL DEFAULT true,
  app public.kiosko_app_key,
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CHECK(length(trim(code))>0), CHECK(length(trim(display_name))>0)
);
CREATE TABLE IF NOT EXISTS public.admin_settings (
  setting_key text PRIMARY KEY,
  setting_value jsonb NOT NULL,
  updated_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  CHECK(length(trim(setting_key))>0)
);
CREATE TABLE IF NOT EXISTS public.admin_audit_events (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  actor_user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  action text NOT NULL,
  entity_type text NOT NULL,
  entity_id text,
  reason text NOT NULL,
  before_data jsonb,
  after_data jsonb,
  request_id uuid,
  occurred_at timestamptz NOT NULL DEFAULT now(),
  CHECK(length(trim(action))>0), CHECK(length(trim(entity_type))>0), CHECK(length(trim(reason))>0)
);
CREATE INDEX IF NOT EXISTS admin_audit_events_time_idx ON public.admin_audit_events(occurred_at DESC);
CREATE INDEX IF NOT EXISTS admin_audit_events_entity_idx ON public.admin_audit_events(entity_type,entity_id,occurred_at DESC);

ALTER TABLE public.network_catalog ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.admin_audit_events ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.network_catalog,public.admin_settings,public.admin_audit_events FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE public.network_catalog,public.admin_settings TO service_role;
GRANT SELECT,INSERT ON TABLE public.admin_audit_events TO service_role;

CREATE TABLE IF NOT EXISTS public.admin_subscription_gifts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  subscription_id uuid NOT NULL REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  client_id uuid NOT NULL REFERENCES public.clients(id) ON DELETE RESTRICT,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  actor_user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  months integer NOT NULL CHECK(months BETWEEN 1 AND 3),
  calendar_year integer NOT NULL CHECK(calendar_year BETWEEN 2020 AND 2200),
  reason text NOT NULL,
  old_expires_at timestamptz,
  new_expires_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK(length(trim(reason))>=4)
);
ALTER TABLE public.admin_subscription_gifts ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.admin_subscription_gifts FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT ON TABLE public.admin_subscription_gifts TO service_role;

CREATE OR REPLACE FUNCTION private.admin_gift_subscription_months(
  p_actor_user_id uuid,p_subscription_id uuid,p_months integer,p_reason text
) RETURNS timestamptz LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_sub public.subscriptions%ROWTYPE; v_year integer; v_budget private.subscription_gift_budgets%ROWTYPE; v_expiry timestamptz;
BEGIN
  IF NOT EXISTS(SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code='platform_admin')
    THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF p_months NOT BETWEEN 1 AND 3 OR p_reason IS NULL OR length(trim(p_reason))<4 THEN RAISE EXCEPTION 'INVALID_GIFT_REQUEST'; END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=p_subscription_id AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'SUBSCRIPTION_NOT_FOUND' USING ERRCODE='P0002'; END IF;
  IF v_sub.client_id IS NULL OR v_sub.organization_id IS NULL THEN RAISE EXCEPTION 'CLIENT_SUBSCRIPTION_REQUIRED' USING ERRCODE='23514'; END IF;
  v_year:=extract(year FROM (now() AT TIME ZONE 'Africa/Douala'))::integer;
  INSERT INTO private.subscription_gift_budgets(organization_id,calendar_year) VALUES(v_sub.organization_id,v_year) ON CONFLICT DO NOTHING;
  SELECT * INTO v_budget FROM private.subscription_gift_budgets WHERE organization_id=v_sub.organization_id AND calendar_year=v_year FOR UPDATE;
  IF v_budget.reserved_months+v_budget.consumed_months+p_months>3 THEN RAISE EXCEPTION 'ANNUAL_GIFT_LIMIT_EXCEEDED' USING ERRCODE='23514'; END IF;
  UPDATE private.subscription_gift_budgets SET consumed_months=consumed_months+p_months,updated_at=now()
    WHERE organization_id=v_sub.organization_id AND calendar_year=v_year;
  v_expiry:=greatest(COALESCE(v_sub.expires_at,now()),now())+make_interval(months=>p_months);
  UPDATE public.subscriptions SET status='active',expires_at=v_expiry,access_period_anchor_at=v_expiry,updated_at=now() WHERE id=v_sub.id;
  INSERT INTO public.admin_subscription_gifts(subscription_id,client_id,organization_id,actor_user_id,months,calendar_year,reason,old_expires_at,new_expires_at)
    VALUES(v_sub.id,v_sub.client_id,v_sub.organization_id,p_actor_user_id,p_months,v_year,trim(p_reason),v_sub.expires_at,v_expiry);
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,entity_id,reason,before_data,after_data)
    VALUES(p_actor_user_id,'subscription.months_gifted','subscription',v_sub.id::text,trim(p_reason),
      jsonb_build_object('expires_at',v_sub.expires_at),jsonb_build_object('expires_at',v_expiry,'gifted_months',p_months));
  RETURN v_expiry;
END $$;
REVOKE ALL ON FUNCTION private.admin_gift_subscription_months(uuid,uuid,integer,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_gift_subscription_months(uuid,uuid,integer,text) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_gift_subscription_months(p_actor_user_id uuid,p_subscription_id uuid,p_months integer,p_reason text)
RETURNS timestamptz LANGUAGE sql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
  SELECT private.admin_gift_subscription_months($1,$2,$3,$4);
$$;
REVOKE ALL ON FUNCTION public.admin_gift_subscription_months(uuid,uuid,integer,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_gift_subscription_months(uuid,uuid,integer,text) TO service_role;

CREATE OR REPLACE FUNCTION private.admin_review_payment(
  p_actor_user_id uuid,p_payment_id uuid,p_approve boolean,p_reason text,p_transaction_id text DEFAULT NULL
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_payment public.payments%ROWTYPE;
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL AND ur.outlet_id IS NULL
      AND ur.revoked_at IS NULL AND r.code='platform_admin'
  ) THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF p_reason IS NULL OR length(trim(p_reason))<4 THEN RAISE EXCEPTION 'REASON_REQUIRED'; END IF;
  SELECT * INTO v_payment FROM public.payments WHERE id=p_payment_id AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'PAYMENT_NOT_FOUND' USING ERRCODE='P0002'; END IF;
  IF v_payment.status <> 'pending' THEN RAISE EXCEPTION 'PAYMENT_NOT_PENDING' USING ERRCODE='23514'; END IF;
  IF p_approve THEN
    IF p_transaction_id IS NULL OR length(trim(p_transaction_id))<3 THEN RAISE EXCEPTION 'TRANSACTION_ID_REQUIRED'; END IF;
    INSERT INTO public.payment_matches(payment_id,transaction_id,matched_by,match_method,notes)
      VALUES(v_payment.id,trim(p_transaction_id),p_actor_user_id,'admin_console',trim(p_reason));
    UPDATE public.payments SET status='matched',recognition_status='recognized',provider_transaction_id=COALESCE(provider_transaction_id,trim(p_transaction_id)),paid_at=COALESCE(paid_at,received_at,now()),updated_at=now()
      WHERE id=v_payment.id;
  ELSE
    UPDATE public.payments SET status='rejected',updated_at=now() WHERE id=v_payment.id;
  END IF;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,entity_id,reason,before_data,after_data)
  VALUES(p_actor_user_id,CASE WHEN p_approve THEN 'payment.validated' ELSE 'payment.rejected' END,'payment',v_payment.id::text,trim(p_reason),
    jsonb_build_object('status',v_payment.status,'recognition_status',v_payment.recognition_status),
    jsonb_build_object('status',CASE WHEN p_approve THEN 'matched' ELSE 'rejected' END,'recognition_status',CASE WHEN p_approve THEN 'recognized' ELSE v_payment.recognition_status END));
END $$;
REVOKE ALL ON FUNCTION private.admin_review_payment(uuid,uuid,boolean,text,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_review_payment(uuid,uuid,boolean,text,text) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_review_payment(p_actor_user_id uuid,p_payment_id uuid,p_approve boolean,p_reason text,p_transaction_id text DEFAULT NULL)
RETURNS void LANGUAGE sql SECURITY INVOKER SET search_path = '' AS $$
  SELECT private.admin_review_payment($1,$2,$3,$4,$5);
$$;
REVOKE ALL ON FUNCTION public.admin_review_payment(uuid,uuid,boolean,text,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_review_payment(uuid,uuid,boolean,text,text) TO service_role;

CREATE OR REPLACE FUNCTION private.admin_dashboard_metrics(p_actor_user_id uuid)
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_month_start timestamptz := date_trunc('month', now() AT TIME ZONE 'Africa/Douala') AT TIME ZONE 'Africa/Douala';
  v_now timestamptz := now();
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id = ur.role_id
    WHERE ur.user_id = p_actor_user_id AND ur.organization_id IS NULL
      AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code = 'platform_admin'
  ) THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE = '42501'; END IF;
  RETURN jsonb_build_object(
    'active_clients', (SELECT count(*) FROM public.clients c WHERE c.status = 'active' AND c.deleted_at IS NULL),
    'month_revenue_xaf', (SELECT COALESCE(sum(p.amount_xaf), 0) FROM public.payments p WHERE p.status = 'matched' AND p.paid_at >= v_month_start AND p.paid_at < v_month_start + interval '1 month' AND p.deleted_at IS NULL),
    'active_trials', (SELECT count(*) FROM public.subscriptions s WHERE s.status = 'trialing' AND s.starts_at <= v_now AND (s.expires_at IS NULL OR s.expires_at > v_now) AND s.deleted_at IS NULL),
    'expiring_7_days', (SELECT count(*) FROM public.subscriptions s WHERE s.status IN ('active','trialing','past_due') AND s.expires_at >= v_now AND s.expires_at < v_now + interval '7 days' AND s.deleted_at IS NULL),
    'pending_payments', (SELECT count(*) FROM public.payments p WHERE p.status = 'pending' AND p.recognition_status IN ('recognized','unrecognized','ambiguous') AND p.deleted_at IS NULL),
    'month_churn', (SELECT count(DISTINCT s.client_id) FROM public.subscriptions s WHERE s.status IN ('cancelled','expired') AND s.updated_at >= v_month_start AND s.updated_at < v_month_start + interval '1 month' AND s.deleted_at IS NULL)
  );
END $$;
REVOKE ALL ON FUNCTION private.admin_dashboard_metrics(uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.admin_dashboard_metrics(uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_dashboard_metrics(p_actor_user_id uuid)
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path = '' AS $$
  SELECT private.admin_dashboard_metrics($1);
$$;
REVOKE ALL ON FUNCTION public.admin_dashboard_metrics(uuid) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.admin_dashboard_metrics(uuid) TO service_role;


CREATE OR REPLACE FUNCTION private.admin_client_subscription_action(
  p_actor_user_id uuid, p_client_id uuid, p_action text, p_reason text
) RETURNS integer LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_count integer;
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id = ur.role_id
    WHERE ur.user_id = p_actor_user_id AND ur.organization_id IS NULL
      AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code = 'platform_admin'
  ) THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE = '42501'; END IF;
  IF p_reason IS NULL OR length(trim(p_reason)) < 4 OR p_action NOT IN ('extend_month','suspend','reactivate') THEN
    RAISE EXCEPTION 'INVALID_CLIENT_ACTION' USING ERRCODE = '22023';
  END IF;
  IF p_action = 'extend_month' THEN
    UPDATE public.subscriptions SET
      expires_at = greatest(COALESCE(expires_at, now()), now()) + interval '1 month',
      ends_at = greatest(COALESCE(expires_at, now()), now()) + interval '1 month',
      access_period_anchor_at = greatest(COALESCE(expires_at, now()), now()) + interval '1 month',
      status = 'active', updated_at = now()
    WHERE client_id = p_client_id AND deleted_at IS NULL;
  ELSIF p_action = 'suspend' THEN
    UPDATE public.subscriptions SET status = 'suspended', updated_at = now()
    WHERE client_id = p_client_id AND deleted_at IS NULL;
  ELSE
    UPDATE public.subscriptions SET status = 'active', updated_at = now()
    WHERE client_id = p_client_id AND deleted_at IS NULL;
  END IF;
  GET DIAGNOSTICS v_count = ROW_COUNT;
  IF v_count = 0 THEN RAISE EXCEPTION 'NO_CLIENT_SUBSCRIPTIONS' USING ERRCODE = 'P0002'; END IF;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,entity_id,reason,after_data)
  VALUES (p_actor_user_id,'client.' || p_action,'client',p_client_id::text,trim(p_reason),jsonb_build_object('subscriptions_affected',v_count));
  RETURN v_count;
END $$;
REVOKE ALL ON FUNCTION private.admin_client_subscription_action(uuid,uuid,text,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_client_subscription_action(uuid,uuid,text,text) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_client_subscription_action(p_actor_user_id uuid,p_client_id uuid,p_action text,p_reason text)
RETURNS integer LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = '' AS $$
  SELECT private.admin_client_subscription_action($1,$2,$3,$4);
$$;
REVOKE ALL ON FUNCTION public.admin_client_subscription_action(uuid,uuid,text,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_client_subscription_action(uuid,uuid,text,text) TO service_role;



-- Transactional catalog/settings writes keep the change and audit record together.
CREATE OR REPLACE FUNCTION private.admin_update_plans(p_actor_user_id uuid,p_items jsonb)
RETURNS integer LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_item jsonb; v_count integer := 0; v_rows integer; v_plan_id uuid;
BEGIN
  IF NOT EXISTS(SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code='platform_admin')
    THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF jsonb_typeof(p_items)<>'array' OR jsonb_array_length(p_items)>100 THEN RAISE EXCEPTION 'INVALID_PLAN_LIST' USING ERRCODE='22023'; END IF;
  FOR v_item IN SELECT item_value FROM jsonb_array_elements(p_items) AS items(item_value) LOOP
    v_plan_id := (v_item->>'id')::uuid;
    IF COALESCE((v_item->>'price_xaf')::bigint,-1)<0 OR COALESCE((v_item->>'duration_days')::integer,0)<1 THEN RAISE EXCEPTION 'INVALID_PLAN_VALUE' USING ERRCODE='22023'; END IF;
    UPDATE public.plans SET price_xaf=(v_item->>'price_xaf')::bigint,duration_days=(v_item->>'duration_days')::integer
      WHERE id=v_plan_id AND deleted_at IS NULL;
    GET DIAGNOSTICS v_rows=ROW_COUNT;
    IF v_rows<>1 THEN RAISE EXCEPTION 'PLAN_NOT_FOUND' USING ERRCODE='P0002'; END IF;
    v_count:=v_count+1;
  END LOOP;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,reason,after_data)
    VALUES(p_actor_user_id,'plans.updated','plans','Plan price/duration update',jsonb_build_object('count',v_count));
  RETURN v_count;
END $$;
REVOKE ALL ON FUNCTION private.admin_update_plans(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_update_plans(uuid,jsonb) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_update_plans(p_actor_user_id uuid,p_items jsonb)
RETURNS integer LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = '' AS $$ SELECT private.admin_update_plans($1,$2); $$;
REVOKE ALL ON FUNCTION public.admin_update_plans(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_update_plans(uuid,jsonb) TO service_role;

CREATE OR REPLACE FUNCTION private.admin_save_settings(p_actor_user_id uuid,p_settings jsonb)
RETURNS integer LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_key text; v_value jsonb; v_count integer:=0;
BEGIN
  IF NOT EXISTS(SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code='platform_admin')
    THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF p_settings IS NULL OR jsonb_typeof(p_settings)<>'object' THEN RAISE EXCEPTION 'INVALID_SETTINGS' USING ERRCODE='22023'; END IF;
  FOR v_key,v_value IN SELECT key,value FROM jsonb_each(p_settings) LOOP
    IF v_key NOT IN ('app_prices_xaf','durations_days','discounts','promo_codes','offline_grace_days') THEN RAISE EXCEPTION 'SETTING_NOT_ALLOWED' USING ERRCODE='22023'; END IF;
    INSERT INTO public.admin_settings(setting_key,setting_value,updated_by,updated_at)
      VALUES(v_key,v_value,p_actor_user_id,now())
      ON CONFLICT(setting_key) DO UPDATE SET setting_value=EXCLUDED.setting_value,updated_by=EXCLUDED.updated_by,updated_at=now();
    v_count:=v_count+1;
  END LOOP;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,reason,after_data)
    VALUES(p_actor_user_id,'settings.updated','admin_settings','Administrative settings update',p_settings);
  RETURN v_count;
END $$;
REVOKE ALL ON FUNCTION private.admin_save_settings(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_save_settings(uuid,jsonb) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_save_settings(p_actor_user_id uuid,p_settings jsonb)
RETURNS integer LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = '' AS $$ SELECT private.admin_save_settings($1,$2); $$;
REVOKE ALL ON FUNCTION public.admin_save_settings(uuid,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_save_settings(uuid,jsonb) TO service_role;

CREATE OR REPLACE FUNCTION private.admin_save_technical_catalog(p_actor_user_id uuid,p_networks jsonb,p_parser_rules jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_item jsonb; v_network_count integer:=0; v_rule_count integer:=0; v_app public.kiosko_app_key;
BEGIN
  IF NOT EXISTS(SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code='platform_admin')
    THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF jsonb_typeof(COALESCE(p_networks,'[]'::jsonb))<>'array' OR jsonb_typeof(COALESCE(p_parser_rules,'[]'::jsonb))<>'array'
     OR jsonb_array_length(COALESCE(p_networks,'[]'::jsonb))>100 OR jsonb_array_length(COALESCE(p_parser_rules,'[]'::jsonb))>100 THEN
    RAISE EXCEPTION 'TECHNICAL_LIST_LIMIT' USING ERRCODE='22023';
  END IF;
  FOR v_item IN SELECT item_value FROM jsonb_array_elements(COALESCE(p_networks,'[]'::jsonb)) AS items(item_value) LOOP
    IF COALESCE(v_item->>'code','') !~ '^[a-zA-Z0-9_-]{2,40}$' OR length(trim(COALESCE(v_item->>'display_name','')))=0 THEN RAISE EXCEPTION 'INVALID_NETWORK'; END IF;
    INSERT INTO public.network_catalog(code,display_name,enabled,app,metadata,updated_at)
      VALUES(v_item->>'code',v_item->>'display_name',COALESCE((v_item->>'enabled')::boolean,true),NULLIF(v_item->>'app','')::public.kiosko_app_key,COALESCE(v_item->'metadata','{}'::jsonb),now())
      ON CONFLICT(code) DO UPDATE SET display_name=EXCLUDED.display_name,enabled=EXCLUDED.enabled,app=EXCLUDED.app,metadata=EXCLUDED.metadata,updated_at=now();
    v_network_count:=v_network_count+1;
  END LOOP;
  FOR v_item IN SELECT item_value FROM jsonb_array_elements(COALESCE(p_parser_rules,'[]'::jsonb)) AS items(item_value) LOOP
    IF COALESCE(v_item->>'provider_code','')='' OR COALESCE(v_item->>'rule_name','')='' OR COALESCE((v_item->>'version')::integer,0)<1
       OR COALESCE(jsonb_typeof(v_item->'rule_definition'),'')<>'object'
       OR lower((v_item->'rule_definition')::text) ~ '"(pin|otp|password|token|sms_body|raw_sms)"[[:space:]]*:' THEN RAISE EXCEPTION 'INVALID_OR_SENSITIVE_PARSER_RULE'; END IF;
    v_app:=NULLIF(v_item->>'app','')::public.kiosko_app_key;
    IF NULLIF(v_item->>'id','') IS NOT NULL THEN
      UPDATE public.parser_rules SET app=v_app,provider_code=v_item->>'provider_code',version=(v_item->>'version')::integer,rule_name=v_item->>'rule_name',rule_definition=v_item->'rule_definition',enabled=COALESCE((v_item->>'enabled')::boolean,true),updated_at=now()
        WHERE id=(v_item->>'id')::uuid AND deleted_at IS NULL;
      IF NOT FOUND THEN RAISE EXCEPTION 'PARSER_RULE_NOT_FOUND' USING ERRCODE='P0002'; END IF;
    ELSE
      INSERT INTO public.parser_rules(app,provider_code,version,rule_name,rule_definition,enabled)
        VALUES(v_app,v_item->>'provider_code',(v_item->>'version')::integer,v_item->>'rule_name',v_item->'rule_definition',COALESCE((v_item->>'enabled')::boolean,true));
    END IF;
    v_rule_count:=v_rule_count+1;
  END LOOP;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,reason,after_data)
    VALUES(p_actor_user_id,'technical_catalog.updated','admin_catalog','Networks/parser rules updated',jsonb_build_object('networks',v_network_count,'parser_rules',v_rule_count));
  RETURN jsonb_build_object('networks',v_network_count,'parser_rules',v_rule_count);
END $$;
REVOKE ALL ON FUNCTION private.admin_save_technical_catalog(uuid,jsonb,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_save_technical_catalog(uuid,jsonb,jsonb) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_save_technical_catalog(p_actor_user_id uuid,p_networks jsonb,p_parser_rules jsonb)
RETURNS jsonb LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = '' AS $$ SELECT private.admin_save_technical_catalog($1,$2,$3); $$;
REVOKE ALL ON FUNCTION public.admin_save_technical_catalog(uuid,jsonb,jsonb) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_save_technical_catalog(uuid,jsonb,jsonb) TO service_role;


-- Promo-code write and audit are one atomic operation.
CREATE OR REPLACE FUNCTION private.admin_save_promo_code(
  p_actor_user_id uuid,
  p_promo_id uuid,
  p_code text,
  p_discount_type text,
  p_discount_value bigint,
  p_starts_at timestamptz,
  p_expires_at timestamptz,
  p_max_redemptions integer,
  p_app public.kiosko_app_key,
  p_active boolean
) RETURNS uuid
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_id uuid; v_before jsonb;
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL
      AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code='platform_admin'
  ) THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF COALESCE(length(trim(p_code)),0)<2 OR p_discount_type NOT IN ('percent','fixed_xaf')
     OR p_discount_value IS NULL OR p_discount_value<1
     OR (p_discount_type='percent' AND p_discount_value>100)
     OR (p_starts_at IS NOT NULL AND p_expires_at IS NOT NULL AND p_expires_at<=p_starts_at)
     OR (p_max_redemptions IS NOT NULL AND p_max_redemptions<1) THEN
    RAISE EXCEPTION 'INVALID_PROMO_CODE' USING ERRCODE='22023';
  END IF;
  IF p_promo_id IS NULL THEN
    INSERT INTO public.promo_codes(code,discount_type,discount_value,starts_at,expires_at,max_redemptions,app,active,created_by)
      VALUES(upper(trim(p_code)),p_discount_type,p_discount_value,p_starts_at,p_expires_at,p_max_redemptions,p_app,COALESCE(p_active,true),p_actor_user_id)
      RETURNING id INTO v_id;
  ELSE
    SELECT jsonb_build_object('code',code,'discount_type',discount_type,'discount_value',discount_value,
      'starts_at',starts_at,'expires_at',expires_at,'max_redemptions',max_redemptions,'app',app,'active',active)
      INTO v_before FROM public.promo_codes WHERE id=p_promo_id AND deleted_at IS NULL FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'PROMO_CODE_NOT_FOUND' USING ERRCODE='P0002'; END IF;
    UPDATE public.promo_codes SET code=upper(trim(p_code)),discount_type=p_discount_type,discount_value=p_discount_value,
      starts_at=p_starts_at,expires_at=p_expires_at,max_redemptions=p_max_redemptions,app=p_app,active=COALESCE(p_active,true),updated_at=now()
      WHERE id=p_promo_id;
    v_id:=p_promo_id;
  END IF;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,entity_id,reason,before_data,after_data)
    VALUES(p_actor_user_id,'promo_code.saved','promo_code',v_id::text,'Promo code created or updated',v_before,
      jsonb_build_object('code',upper(trim(p_code)),'discount_type',p_discount_type,'discount_value',p_discount_value,
        'starts_at',p_starts_at,'expires_at',p_expires_at,'max_redemptions',p_max_redemptions,'app',p_app,'active',COALESCE(p_active,true)));
  RETURN v_id;
END $$;
REVOKE ALL ON FUNCTION private.admin_save_promo_code(uuid,uuid,text,text,bigint,timestamptz,timestamptz,integer,public.kiosko_app_key,boolean) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_save_promo_code(uuid,uuid,text,text,bigint,timestamptz,timestamptz,integer,public.kiosko_app_key,boolean) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_save_promo_code(
  p_actor_user_id uuid,p_promo_id uuid,p_code text,p_discount_type text,p_discount_value bigint,
  p_starts_at timestamptz,p_expires_at timestamptz,p_max_redemptions integer,p_app public.kiosko_app_key,p_active boolean
) RETURNS uuid LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = '' AS $$
  SELECT private.admin_save_promo_code($1,$2,$3,$4,$5,$6,$7,$8,$9,$10);
$$;
REVOKE ALL ON FUNCTION public.admin_save_promo_code(uuid,uuid,text,text,bigint,timestamptz,timestamptz,integer,public.kiosko_app_key,boolean) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_save_promo_code(uuid,uuid,text,text,bigint,timestamptz,timestamptz,integer,public.kiosko_app_key,boolean) TO service_role;

COMMIT;
