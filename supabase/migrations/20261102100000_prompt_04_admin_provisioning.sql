-- Kiosko Prompt 0.4 — administrator-only provisioning prerequisites.
-- PREPARED ONLY. Apply after 0.2 + 0.3 on a disposable local Supabase/PostgreSQL first.
BEGIN;

GRANT USAGE ON SCHEMA private TO service_role;

-- The device cap is two distinct physical device IDs per organization/outlet, regardless of app package.
ALTER TABLE public.devices
  ADD COLUMN IF NOT EXISTS organization_id uuid REFERENCES public.organizations(id) ON DELETE RESTRICT,
  ADD COLUMN IF NOT EXISTS outlet_id uuid,
  ADD COLUMN IF NOT EXISTS auth_session_id uuid,
  ADD COLUMN IF NOT EXISTS revoked_reason text;

DO $$ BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint WHERE conrelid='public.devices'::regclass
      AND conname='devices_outlet_same_organization_fk'
  ) THEN
    ALTER TABLE public.devices ADD CONSTRAINT devices_outlet_same_organization_fk
      FOREIGN KEY (organization_id,outlet_id)
      REFERENCES public.outlets(organization_id,id) ON DELETE RESTRICT;
  END IF;
END $$;

CREATE INDEX IF NOT EXISTS devices_active_outlet_created_idx
  ON public.devices(organization_id,outlet_id,created_at)
  WHERE revoked_at IS NULL AND deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS devices_auth_session_active_idx
  ON public.devices(auth_session_id) WHERE revoked_at IS NULL AND deleted_at IS NULL;

ALTER TABLE public.subscriptions
  ADD COLUMN IF NOT EXISTS discount_percent numeric(7,4) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS base_price_xaf bigint,
  ADD COLUMN IF NOT EXISTS discount_amount_xaf bigint NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS final_price_xaf bigint,
  ADD COLUMN IF NOT EXISTS trial_ends_at timestamptz;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_price_breakdown_nonnegative') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_price_breakdown_nonnegative
      CHECK ((base_price_xaf IS NULL OR base_price_xaf >= 0) AND discount_amount_xaf >= 0
        AND (final_price_xaf IS NULL OR final_price_xaf >= 0));
  END IF;
END $$;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_discount_percent_range') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_discount_percent_range
      CHECK (discount_percent BETWEEN 0 AND 100);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_trial_end_order') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_trial_end_order
      CHECK (trial_ends_at IS NULL OR trial_ends_at >= starts_at);
  END IF;
END $$;

-- No PIN is stored server-side. The four-digit app switch/unlock code is local-only.
CREATE TABLE IF NOT EXISTS public.account_security (
  user_id uuid PRIMARY KEY REFERENCES public.users(id) ON DELETE CASCADE,
  must_change_password boolean NOT NULL DEFAULT true,
  password_changed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT account_security_password_state_consistent CHECK (
    must_change_password OR password_changed_at IS NOT NULL
  )
);
ALTER TABLE public.account_security ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.account_security FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.account_security TO service_role;

-- A provisioned account cannot read or write business data until both gates pass:
-- mandatory password change is complete and this exact Auth session owns an active device.
CREATE OR REPLACE FUNCTION private.current_user_record_id()
RETURNS uuid LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
  SELECT u.id
  FROM public.users u
  WHERE u.auth_user_id=(SELECT auth.uid()) AND u.status='active' AND u.deleted_at IS NULL
    AND NOT EXISTS (SELECT 1 FROM public.account_security a
      WHERE a.user_id=u.id AND a.must_change_password)
    AND EXISTS (SELECT 1 FROM public.devices d
      WHERE d.user_id=u.id AND d.auth_session_id=NULLIF((SELECT auth.jwt()->>'session_id'),'')::uuid
        AND d.revoked_at IS NULL AND d.deleted_at IS NULL)
  LIMIT 1;
$$;
REVOKE ALL ON FUNCTION private.current_user_record_id() FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.current_user_record_id() TO authenticated;

-- This invoker wrapper is used only to authorize a provisioning request with the
-- caller's JWT. It does not trust user_metadata or client-provided role claims.
CREATE OR REPLACE FUNCTION public.can_provision_account(
  p_organization_id uuid DEFAULT NULL,
  p_outlet_id uuid DEFAULT NULL,
  p_role_code text DEFAULT 'owner'
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND (
      (SELECT private.is_admin())
      OR (
        p_organization_id IS NOT NULL
        AND p_outlet_id IS NULL
        AND (SELECT private.has_org_role(
          p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
        ))
      )
      OR (
        p_organization_id IS NOT NULL
        AND p_outlet_id IS NOT NULL
        AND p_role_code IN ('operator','viewer')
        AND (
          (SELECT private.has_org_role(
            p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
          ))
          OR (SELECT private.has_outlet_role(
            p_organization_id,p_outlet_id,ARRAY['manager']::text[]
          ))
        )
      )
    );
$$;
REVOKE ALL ON FUNCTION public.can_provision_account(uuid,uuid,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.can_provision_account(uuid,uuid,text) TO authenticated;

CREATE OR REPLACE FUNCTION private.finalize_client_account(
  p_auth_user_id uuid,
  p_full_name text,
  p_phone_e164 text,
  p_email text,
  p_organization_name text,
  p_organization_slug text,
  p_outlet_name text,
  p_outlet_code text,
  p_app_plans jsonb,
  p_trial_days integer DEFAULT 0,
  p_discount_percent numeric DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
VOLATILE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_org_id uuid;
  v_outlet_id uuid;
  v_user_id uuid;
  v_client_id uuid;
  v_owner_role_id uuid;
  v_item jsonb;
  v_app public.kiosko_app_key;
  v_plan public.plans%ROWTYPE;
  v_subscription_id uuid;
  v_result_apps jsonb := '[]'::jsonb;
  v_start timestamptz := now();
  v_trial_end timestamptz;
  v_expiry timestamptz;
  v_discount_amount bigint;
  v_final_price bigint;
BEGIN
  IF p_auth_user_id IS NULL OR NULLIF(trim(p_full_name),'') IS NULL
     OR p_phone_e164 IS NULL OR p_phone_e164 !~ '^\+[1-9][0-9]{7,14}$'
     OR NULLIF(trim(p_organization_name),'') IS NULL
     OR NULLIF(trim(p_organization_slug),'') IS NULL
     OR NULLIF(trim(p_outlet_name),'') IS NULL
     OR NULLIF(trim(p_outlet_code),'') IS NULL
     OR p_app_plans IS NULL OR jsonb_typeof(p_app_plans) <> 'array' OR jsonb_array_length(p_app_plans)=0
     OR p_trial_days IS NULL OR p_trial_days NOT BETWEEN 0 AND 90 OR p_discount_percent IS NULL OR p_discount_percent NOT BETWEEN 0 AND 100 THEN
    RAISE EXCEPTION 'Invalid provisioning payload' USING ERRCODE='22023';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM auth.users WHERE id=p_auth_user_id AND phone=p_phone_e164) THEN
    RAISE EXCEPTION 'Auth identity missing or phone mismatch' USING ERRCODE='23503';
  END IF;

  IF EXISTS (
    SELECT 1 FROM jsonb_array_elements(p_app_plans) AS a(value)
    GROUP BY value->>'app_code' HAVING count(*) > 1
  ) THEN RAISE EXCEPTION 'An application may only be provisioned once' USING ERRCODE='22023'; END IF;

  INSERT INTO public.organizations(name,slug,status)
    VALUES (trim(p_organization_name),lower(trim(p_organization_slug)),'active')
    RETURNING id INTO v_org_id;
  INSERT INTO public.outlets(organization_id,code,name,status)
    VALUES (v_org_id,trim(p_outlet_code),trim(p_outlet_name),'active')
    RETURNING id INTO v_outlet_id;

  INSERT INTO public.profiles(id,display_name,preferred_locale)
    VALUES (p_auth_user_id,trim(p_full_name),'fr')
    ON CONFLICT (id) DO UPDATE SET display_name=EXCLUDED.display_name;
  INSERT INTO public.users(auth_user_id,email,phone_e164,display_name,status)
    VALUES (p_auth_user_id,NULLIF(trim(p_email),''),p_phone_e164,trim(p_full_name),'active')
    RETURNING id INTO v_user_id;
  INSERT INTO public.clients(
    organization_id,client_code,display_name,phone_e164,email,created_by,status
  ) VALUES (
    v_org_id,'CLI-'||upper(substr(replace(p_auth_user_id::text,'-',''),1,12)),
    trim(p_full_name),p_phone_e164,NULLIF(trim(p_email),''),v_user_id,'active'
  ) RETURNING id INTO v_client_id;

  SELECT id INTO v_owner_role_id FROM public.roles WHERE code='owner' AND deleted_at IS NULL;
  IF v_owner_role_id IS NULL THEN RAISE EXCEPTION 'Owner role is not seeded' USING ERRCODE='23503'; END IF;
  INSERT INTO public.organization_members(organization_id,user_id,role)
    VALUES (v_org_id,p_auth_user_id,'owner');
  INSERT INTO public.user_roles(user_id,role_id,organization_id,outlet_id,granted_by)
    VALUES (v_user_id,v_owner_role_id,v_org_id,NULL,v_user_id);
  INSERT INTO public.account_security(user_id,must_change_password)
    VALUES (v_user_id,true);

  FOR v_item IN SELECT value FROM jsonb_array_elements(p_app_plans) LOOP
    v_app := (v_item->>'app_code')::public.kiosko_app_key;
    SELECT * INTO v_plan FROM public.plans
      WHERE id=(v_item->>'plan_id')::uuid AND app=v_app AND active AND deleted_at IS NULL;
    IF NOT FOUND THEN
      RAISE EXCEPTION 'Active plan does not match application %',v_app USING ERRCODE='22023';
    END IF;
    INSERT INTO public.client_apps(client_id,app,enabled,configured_by)
      VALUES (v_client_id,v_app,true,v_user_id);
    INSERT INTO public.app_installations(organization_id,app_code,enabled)
      VALUES (v_org_id,v_app::text,true);
    IF lower(trim(v_plan.tier_code)) NOT IN ('essentiel','essential','pro','réseau','reseau','network') THEN
      RAISE EXCEPTION 'Unsupported offline grace tier: %',v_plan.tier_code USING ERRCODE='22023';
    END IF;
    v_trial_end := CASE WHEN p_trial_days>0 THEN v_start + make_interval(days=>p_trial_days) ELSE NULL END;
    v_expiry := v_start + make_interval(days=>p_trial_days + v_plan.duration_days);
    v_discount_amount := round(v_plan.price_xaf::numeric * p_discount_percent / 100)::bigint;
    v_final_price := v_plan.price_xaf - v_discount_amount;
    INSERT INTO public.subscriptions(
      organization_id,client_id,outlet_id,app,plan_id,tier_code,status,starts_at,ends_at,expires_at,
      auto_renew,created_by,grace_days,discount_percent,base_price_xaf,discount_amount_xaf,
      final_price_xaf,trial_ends_at
    ) VALUES (
      v_org_id,v_client_id,v_outlet_id,v_app,v_plan.id,v_plan.tier_code,
      CASE WHEN p_trial_days>0 THEN 'trialing' ELSE 'active' END,
      v_start,v_expiry,v_expiry,false,v_user_id,
      CASE WHEN lower(trim(v_plan.tier_code)) IN ('réseau','reseau','network') THEN 14 ELSE 7 END,
      p_discount_percent,v_plan.price_xaf,v_discount_amount,v_final_price,v_trial_end
    ) RETURNING id INTO v_subscription_id;
    v_result_apps := v_result_apps || jsonb_build_array(jsonb_build_object(
      'app_code',v_app::text,'subscription_id',v_subscription_id,'plan_id',v_plan.id,
      'tier_code',v_plan.tier_code,'trial_ends_at',v_trial_end,'expires_at',v_expiry,
      'discount_percent',p_discount_percent,'base_price_xaf',v_plan.price_xaf,
      'discount_amount_xaf',v_discount_amount,'final_price_xaf',v_final_price
    ));
  END LOOP;

  INSERT INTO public.audit_log(actor_user_id,organization_id,action,entity_table,entity_id,metadata)
    VALUES (v_user_id,v_org_id,'account.provisioned','clients',v_client_id::text,
      jsonb_build_object('app_count',jsonb_array_length(v_result_apps),'created_by','platform_admin'));

  RETURN jsonb_build_object('organization_id',v_org_id,'outlet_id',v_outlet_id,
    'user_id',v_user_id,'client_id',v_client_id,'apps',v_result_apps,
    'download_status','pending_apk_release');
END;
$$;
REVOKE ALL ON FUNCTION private.finalize_client_account(uuid,text,text,text,text,text,text,text,jsonb,integer,numeric) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.finalize_client_account(uuid,text,text,text,text,text,text,text,jsonb,integer,numeric) TO service_role;

CREATE OR REPLACE FUNCTION public.finalize_client_account(
  p_auth_user_id uuid,p_full_name text,p_phone_e164 text,p_email text,
  p_organization_name text,p_organization_slug text,p_outlet_name text,p_outlet_code text,
  p_app_plans jsonb,p_trial_days integer DEFAULT 0,p_discount_percent numeric DEFAULT 0
)
RETURNS jsonb LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.finalize_client_account($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11); $$;
REVOKE ALL ON FUNCTION public.finalize_client_account(uuid,text,text,text,text,text,text,text,jsonb,integer,numeric) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.finalize_client_account(uuid,text,text,text,text,text,text,text,jsonb,integer,numeric) TO service_role;

CREATE OR REPLACE FUNCTION private.finalize_staff_account(
  p_auth_user_id uuid,p_full_name text,p_phone_e164 text,p_email text,
  p_organization_id uuid,p_outlet_id uuid,p_role_code text,p_granted_by_auth_user_id uuid
)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_user_id uuid; v_actor_id uuid; v_role_id uuid;
BEGIN
  IF p_role_code NOT IN ('operator','viewer') THEN RAISE EXCEPTION 'Only operator/viewer staff roles may be provisioned here' USING ERRCODE='42501'; END IF;
  IF NOT EXISTS (SELECT 1 FROM auth.users WHERE id=p_auth_user_id AND phone=p_phone_e164) THEN
    RAISE EXCEPTION 'Auth identity missing or phone mismatch' USING ERRCODE='23503';
  END IF;
  SELECT id INTO v_actor_id FROM public.users WHERE auth_user_id=p_granted_by_auth_user_id AND status='active' AND deleted_at IS NULL;
  IF v_actor_id IS NULL THEN RAISE EXCEPTION 'Provisioning actor not found' USING ERRCODE='42501'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.outlets WHERE id=p_outlet_id AND organization_id=p_organization_id AND status='active' AND deleted_at IS NULL) THEN
    RAISE EXCEPTION 'Outlet does not belong to organization' USING ERRCODE='22023';
  END IF;
  INSERT INTO public.profiles(id,display_name,preferred_locale) VALUES (p_auth_user_id,trim(p_full_name),'fr')
    ON CONFLICT (id) DO UPDATE SET display_name=EXCLUDED.display_name;
  INSERT INTO public.users(auth_user_id,email,phone_e164,display_name,status,created_by)
    VALUES (p_auth_user_id,NULLIF(trim(p_email),''),p_phone_e164,trim(p_full_name),'active',v_actor_id)
    RETURNING id INTO v_user_id;
  SELECT id INTO v_role_id FROM public.roles WHERE code=p_role_code AND deleted_at IS NULL;
  IF v_role_id IS NULL THEN RAISE EXCEPTION 'Staff role is not seeded' USING ERRCODE='23503'; END IF;
  INSERT INTO public.user_roles(user_id,role_id,organization_id,outlet_id,granted_by)
    VALUES (v_user_id,v_role_id,p_organization_id,p_outlet_id,v_actor_id);
  INSERT INTO public.account_security(user_id,must_change_password) VALUES(v_user_id,true);
  INSERT INTO public.audit_log(actor_user_id,organization_id,action,entity_table,entity_id,metadata)
    VALUES(v_actor_id,p_organization_id,'staff.provisioned','users',v_user_id::text,
      jsonb_build_object('outlet_id',p_outlet_id,'role_code',p_role_code));
  RETURN jsonb_build_object('user_id',v_user_id,'outlet_id',p_outlet_id,'role_code',p_role_code);
END;
$$;
REVOKE ALL ON FUNCTION private.finalize_staff_account(uuid,text,text,text,uuid,uuid,text,uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.finalize_staff_account(uuid,text,text,text,uuid,uuid,text,uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.finalize_staff_account(
  p_auth_user_id uuid,p_full_name text,p_phone_e164 text,p_email text,
  p_organization_id uuid,p_outlet_id uuid,p_role_code text,p_granted_by_auth_user_id uuid
)
RETURNS jsonb LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.finalize_staff_account($1,$2,$3,$4,$5,$6,$7,$8); $$;
REVOKE ALL ON FUNCTION public.finalize_staff_account(uuid,text,text,text,uuid,uuid,text,uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.finalize_staff_account(uuid,text,text,text,uuid,uuid,text,uuid) TO service_role;

CREATE OR REPLACE FUNCTION private.current_account_access_status()
RETURNS TABLE(must_change_password boolean,password_changed_at timestamptz)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
  SELECT a.must_change_password,a.password_changed_at
  FROM public.account_security a
  JOIN public.users u ON u.id=a.user_id
  WHERE u.auth_user_id=(SELECT auth.uid()) AND u.status='active' AND u.deleted_at IS NULL
  LIMIT 1;
$$;
REVOKE ALL ON FUNCTION private.current_account_access_status() FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.current_account_access_status() TO authenticated;
CREATE OR REPLACE FUNCTION public.current_account_access_status()
RETURNS TABLE(must_change_password boolean,password_changed_at timestamptz)
LANGUAGE sql STABLE SECURITY INVOKER SET search_path = ''
AS $$ SELECT * FROM private.current_account_access_status(); $$;
REVOKE ALL ON FUNCTION public.current_account_access_status() FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.current_account_access_status() TO authenticated;

CREATE OR REPLACE FUNCTION private.complete_first_password_change(p_auth_user_id uuid)
RETURNS void LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
  IF p_auth_user_id IS NULL THEN RAISE EXCEPTION 'Auth user is required' USING ERRCODE='22023'; END IF;
  UPDATE public.account_security a SET must_change_password=false,password_changed_at=now(),updated_at=now()
  FROM public.users u, auth.users au
  WHERE a.user_id=u.id AND u.auth_user_id=au.id AND au.id=p_auth_user_id
    AND u.status='active' AND u.deleted_at IS NULL AND au.updated_at > a.created_at;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'Change the temporary password before unlocking application data' USING ERRCODE='42501';
  END IF;
END;
$$;
REVOKE ALL ON FUNCTION private.complete_first_password_change(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.complete_first_password_change(uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.complete_first_password_change(p_auth_user_id uuid)
RETURNS void LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.complete_first_password_change($1); $$;
REVOKE ALL ON FUNCTION public.complete_first_password_change(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.complete_first_password_change(uuid) TO service_role;

-- This RPC must be called immediately after phone/password login and before
-- reading business data. The oldest active device is revoked atomically.
CREATE OR REPLACE FUNCTION private.register_current_device(
  p_device_id text,p_app_code text,p_organization_id uuid,p_outlet_id uuid,
  p_app_version_code bigint,p_apk_signature_sha256 text DEFAULT NULL
)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_user_id uuid; v_session_id uuid; v_existing uuid; v_oldest_device_id text; v_count integer; v_device_known boolean;
BEGIN
  IF (SELECT auth.uid()) IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  IF p_device_id IS NULL OR length(trim(p_device_id))<12 OR p_app_version_code IS NULL OR p_app_version_code<=0
     OR p_organization_id IS NULL OR p_app_code IS NULL OR p_app_code NOT IN ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel') THEN
    RAISE EXCEPTION 'Invalid device registration' USING ERRCODE='22023';
  END IF;
  v_session_id := NULLIF((SELECT auth.jwt()->>'session_id'),'')::uuid;
  IF v_session_id IS NULL THEN RAISE EXCEPTION 'Auth session id missing' USING ERRCODE='42501'; END IF;
  SELECT id INTO v_user_id FROM public.users WHERE auth_user_id=(SELECT auth.uid()) AND status='active' AND deleted_at IS NULL;
  IF v_user_id IS NULL THEN RAISE EXCEPTION 'Application account is not provisioned' USING ERRCODE='42501'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_user_id AND ur.organization_id=p_organization_id AND ur.revoked_at IS NULL
      AND r.code IN ('owner','mother_account','org_admin','manager','operator','viewer')
      AND (ur.outlet_id IS NULL OR ur.outlet_id=p_outlet_id)
  ) THEN RAISE EXCEPTION 'No role for requested outlet' USING ERRCODE='42501'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.subscriptions s
    WHERE s.organization_id=p_organization_id
      AND s.app::text=p_app_code AND s.outlet_id IS NOT DISTINCT FROM p_outlet_id
      AND private.subscription_access_allowed(s.id, now())
      AND s.deleted_at IS NULL
  ) THEN RAISE EXCEPTION 'Application subscription is not active' USING ERRCODE='42501'; END IF;

  PERFORM pg_advisory_xact_lock(hashtextextended(p_organization_id::text||':'||COALESCE(p_outlet_id::text,'__organization__'),0));
  SELECT id INTO v_existing FROM public.devices
    WHERE user_id=v_user_id AND device_id=p_device_id AND app=p_app_code::public.kiosko_app_key
      AND revoked_at IS NULL AND deleted_at IS NULL
    FOR UPDATE;
  IF v_existing IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM public.devices d WHERE d.id=v_existing
      AND d.organization_id=p_organization_id AND d.outlet_id IS NOT DISTINCT FROM p_outlet_id
      AND d.app=p_app_code::public.kiosko_app_key
  ) THEN
    RAISE EXCEPTION 'A registered device cannot be moved across outlet scopes' USING ERRCODE='42501';
  END IF;
  IF v_existing IS NULL THEN
    SELECT EXISTS (SELECT 1 FROM public.devices d
      WHERE d.organization_id=p_organization_id AND d.outlet_id IS NOT DISTINCT FROM p_outlet_id
        AND d.device_id=p_device_id AND d.revoked_at IS NULL AND d.deleted_at IS NULL)
      INTO v_device_known;
    SELECT count(DISTINCT device_id) INTO v_count FROM public.devices
      WHERE organization_id=p_organization_id AND outlet_id IS NOT DISTINCT FROM p_outlet_id
        AND revoked_at IS NULL AND deleted_at IS NULL;
    IF v_count >= 2 AND NOT v_device_known THEN
      SELECT device_id INTO v_oldest_device_id FROM public.devices
        WHERE organization_id=p_organization_id AND outlet_id IS NOT DISTINCT FROM p_outlet_id
          AND revoked_at IS NULL AND deleted_at IS NULL
        GROUP BY device_id ORDER BY min(created_at),device_id LIMIT 1;
      UPDATE public.devices SET revoked_at=now(),revoked_reason='DEVICE_LIMIT_OLDEST_REVOKED',auth_session_id=NULL
        WHERE organization_id=p_organization_id AND outlet_id IS NOT DISTINCT FROM p_outlet_id
          AND device_id=v_oldest_device_id AND revoked_at IS NULL AND deleted_at IS NULL;
    END IF;
    INSERT INTO public.devices(user_id,device_id,organization_id,outlet_id,app,app_version_code,
      apk_signature_sha256,auth_session_id,last_seen_at)
    VALUES(v_user_id,p_device_id,p_organization_id,p_outlet_id,p_app_code::public.kiosko_app_key,
      p_app_version_code,p_apk_signature_sha256,v_session_id,now()) RETURNING id INTO v_existing;
  ELSE
    UPDATE public.devices SET auth_session_id=v_session_id,last_seen_at=now(),
      app_version_code=p_app_version_code,apk_signature_sha256=p_apk_signature_sha256,
      organization_id=p_organization_id,outlet_id=p_outlet_id
    WHERE id=v_existing;
  END IF;

  IF v_oldest_device_id IS NOT NULL THEN
    INSERT INTO public.notifications(recipient_user_id,app,event_key,title_key,body_key,payload,status,channel)
    SELECT DISTINCT ur.user_id,p_app_code::public.kiosko_app_key,
      'device.replaced.'||md5(v_oldest_device_id)||'.'||v_existing::text,
      'device.new.title','device.oldest_closed.body',
      jsonb_build_object('outlet_id',p_outlet_id,'closed_device_id',md5(v_oldest_device_id),'new_device_id',v_existing),
      'created'::public.kiosko_notification_status,'in_app'
    FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.organization_id=p_organization_id AND ur.revoked_at IS NULL
      AND ur.outlet_id IS NULL AND r.code IN ('owner','mother_account','org_admin')
      ;
  END IF;
  RETURN jsonb_build_object('device_id',v_existing,'closed_oldest_device_id',CASE WHEN v_oldest_device_id IS NULL THEN NULL ELSE md5(v_oldest_device_id) END,
    'closed_oldest',v_oldest_device_id IS NOT NULL,'server_time',clock_timestamp());
END;
$$;
REVOKE ALL ON FUNCTION private.register_current_device(text,text,uuid,uuid,bigint,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.register_current_device(text,text,uuid,uuid,bigint,text) TO authenticated;
CREATE OR REPLACE FUNCTION public.register_current_device(
  p_device_id text,p_app_code text,p_organization_id uuid,p_outlet_id uuid,
  p_app_version_code bigint,p_apk_signature_sha256 text DEFAULT NULL
)
RETURNS jsonb LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.register_current_device($1,$2,$3,$4,$5,$6); $$;
REVOKE ALL ON FUNCTION public.register_current_device(text,text,uuid,uuid,bigint,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.register_current_device(text,text,uuid,uuid,bigint,text) TO authenticated;


-- Owner/org_admin can revoke any device in the organization; a manager can revoke
-- devices only for the outlet assigned to that manager. JWT session binding is
-- checked by current_user_record_id(), so a logged-out session cannot act.
CREATE OR REPLACE FUNCTION private.revoke_user_device(
  p_device_id text,p_organization_id uuid,p_outlet_id uuid DEFAULT NULL
) RETURNS integer
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_actor_id uuid; v_revoked integer;
BEGIN
  v_actor_id := (SELECT private.current_user_record_id());
  IF v_actor_id IS NULL OR p_device_id IS NULL OR p_organization_id IS NULL THEN
    RAISE EXCEPTION 'Authenticated active device required' USING ERRCODE='42501';
  END IF;
  IF NOT (
    (SELECT private.has_org_role(p_organization_id,ARRAY['owner','mother_account','org_admin']::text[]))
    OR (p_outlet_id IS NOT NULL AND (SELECT private.has_outlet_role(
      p_organization_id,p_outlet_id,ARRAY['manager']::text[]
    )))
  ) THEN RAISE EXCEPTION 'Device revocation denied' USING ERRCODE='42501'; END IF;
  UPDATE public.devices SET revoked_at=now(),revoked_reason='REMOTE_LOGOUT',auth_session_id=NULL
  WHERE organization_id=p_organization_id AND device_id=p_device_id
    AND (p_outlet_id IS NULL OR outlet_id=p_outlet_id)
    AND revoked_at IS NULL AND deleted_at IS NULL;
  GET DIAGNOSTICS v_revoked = ROW_COUNT;
  RETURN v_revoked;
END;
$$;
REVOKE ALL ON FUNCTION private.revoke_user_device(text,uuid,uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.revoke_user_device(text,uuid,uuid) TO authenticated;
CREATE OR REPLACE FUNCTION public.revoke_user_device(
  p_device_id text,p_organization_id uuid,p_outlet_id uuid DEFAULT NULL
) RETURNS integer
LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.revoke_user_device($1,$2,$3); $$;
REVOKE ALL ON FUNCTION public.revoke_user_device(text,uuid,uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.revoke_user_device(text,uuid,uuid) TO authenticated;

-- Per-account password-attempt throttle; only the server-side login function can read/write it.
CREATE TABLE IF NOT EXISTS private.login_attempt_locks (
  identity_hash bytea PRIMARY KEY,
  failed_attempts integer NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
  locked_until timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now()
);
REVOKE ALL ON TABLE private.login_attempt_locks FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE private.login_attempt_locks TO service_role;

CREATE OR REPLACE FUNCTION private.get_login_lock(p_phone_e164 text)
RETURNS timestamptz LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
  SELECT l.locked_until FROM private.login_attempt_locks l
  WHERE l.identity_hash=extensions.digest(convert_to(lower(trim(p_phone_e164)),'UTF8'),'sha256')
    AND l.locked_until>now();
$$;
REVOKE ALL ON FUNCTION private.get_login_lock(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.get_login_lock(text) TO service_role;
CREATE OR REPLACE FUNCTION public.get_login_lock(p_phone_e164 text)
RETURNS timestamptz LANGUAGE sql STABLE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.get_login_lock($1); $$;
REVOKE ALL ON FUNCTION public.get_login_lock(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.get_login_lock(text) TO service_role;

CREATE OR REPLACE FUNCTION private.record_login_result(p_phone_e164 text,p_succeeded boolean)
RETURNS timestamptz LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_locked_until timestamptz;
BEGIN
  IF p_phone_e164 IS NULL OR p_phone_e164 !~ '^\+[1-9][0-9]{7,14}$' THEN
    RAISE EXCEPTION 'Invalid login identity' USING ERRCODE='22023';
  END IF;
  IF p_succeeded THEN
    DELETE FROM private.login_attempt_locks
      WHERE identity_hash=extensions.digest(convert_to(lower(trim(p_phone_e164)),'UTF8'),'sha256');
    RETURN NULL;
  END IF;
  INSERT INTO private.login_attempt_locks(identity_hash,failed_attempts,locked_until,updated_at)
    VALUES(extensions.digest(convert_to(lower(trim(p_phone_e164)),'UTF8'),'sha256'),1,NULL,now())
  ON CONFLICT (identity_hash) DO UPDATE SET
    failed_attempts=CASE WHEN private.login_attempt_locks.locked_until IS NOT NULL
      AND private.login_attempt_locks.locked_until<=now() THEN 1
      ELSE private.login_attempt_locks.failed_attempts+1 END,
    locked_until=CASE WHEN (CASE WHEN private.login_attempt_locks.locked_until IS NOT NULL
      AND private.login_attempt_locks.locked_until<=now() THEN 1
      ELSE private.login_attempt_locks.failed_attempts+1 END)>=5
      THEN now()+interval '15 minutes' ELSE NULL END,
    updated_at=now()
  RETURNING locked_until INTO v_locked_until;
  RETURN v_locked_until;
END;
$$;
REVOKE ALL ON FUNCTION private.record_login_result(text,boolean) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.record_login_result(text,boolean) TO service_role;
CREATE OR REPLACE FUNCTION public.record_login_result(p_phone_e164 text,p_succeeded boolean)
RETURNS timestamptz LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.record_login_result($1,$2); $$;
REVOKE ALL ON FUNCTION public.record_login_result(text,boolean) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.record_login_result(text,boolean) TO service_role;

CREATE OR REPLACE FUNCTION private.get_password_reset_route(p_phone_e164 text)
RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
  SELECT jsonb_build_object('has_account',true,'email',u.email)
  FROM public.users u
  WHERE u.phone_e164=p_phone_e164 AND u.status='active' AND u.deleted_at IS NULL
  ORDER BY u.created_at DESC LIMIT 1;
$$;
REVOKE ALL ON FUNCTION private.get_password_reset_route(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.get_password_reset_route(text) TO service_role;
CREATE OR REPLACE FUNCTION public.get_password_reset_route(p_phone_e164 text)
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.get_password_reset_route($1); $$;
REVOKE ALL ON FUNCTION public.get_password_reset_route(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.get_password_reset_route(text) TO service_role;

CREATE TABLE IF NOT EXISTS private.manual_password_reset_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  requested_at timestamptz NOT NULL DEFAULT now(),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','verified','completed','rejected')),
  verified_at timestamptz,
  processed_at timestamptz,
  processed_by uuid REFERENCES public.users(id) ON DELETE SET NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS manual_password_reset_one_pending_per_user
  ON private.manual_password_reset_requests(user_id) WHERE status IN ('pending','verified');
REVOKE ALL ON TABLE private.manual_password_reset_requests FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE ON TABLE private.manual_password_reset_requests TO service_role;
CREATE OR REPLACE FUNCTION private.create_manual_password_reset_request(p_phone_e164 text)
RETURNS uuid LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_user_id uuid; v_request_id uuid;
BEGIN
  SELECT id INTO v_user_id FROM public.users
    WHERE phone_e164=p_phone_e164 AND status='active' AND deleted_at IS NULL AND email IS NULL
    ORDER BY created_at DESC LIMIT 1;
  IF v_user_id IS NULL THEN RETURN NULL; END IF;
  INSERT INTO private.manual_password_reset_requests(user_id)
    VALUES(v_user_id) ON CONFLICT DO NOTHING RETURNING id INTO v_request_id;
  IF v_request_id IS NULL THEN
    SELECT id INTO v_request_id FROM private.manual_password_reset_requests
      WHERE user_id=v_user_id AND status IN ('pending','verified') LIMIT 1;
  END IF;
  RETURN v_request_id;
END;
$$;
REVOKE ALL ON FUNCTION private.create_manual_password_reset_request(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.create_manual_password_reset_request(text) TO service_role;
CREATE OR REPLACE FUNCTION public.create_manual_password_reset_request(p_phone_e164 text)
RETURNS uuid LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.create_manual_password_reset_request($1); $$;
REVOKE ALL ON FUNCTION public.create_manual_password_reset_request(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.create_manual_password_reset_request(text) TO service_role;

COMMENT ON TABLE public.account_security IS 'First-login password gate only. Local four-digit codes and biometrics are never uploaded.';
COMMENT ON FUNCTION public.register_current_device(text,text,uuid,uuid,bigint,text) IS 'Atomically enforces a two-active-device cap per outlet/application; revokes the oldest device and notifies the owner.';



CREATE OR REPLACE FUNCTION private.list_manual_password_reset_requests()
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_admin_id uuid;
BEGIN
  v_admin_id := (SELECT private.current_user_record_id());
  IF v_admin_id IS NULL OR NOT (SELECT private.is_admin()) THEN
    RAISE EXCEPTION 'Platform administrator required' USING ERRCODE='42501';
  END IF;
  RETURN COALESCE((
    SELECT jsonb_agg(jsonb_build_object(
      'request_id',r.id,'requested_at',r.requested_at,'phone_e164',u.phone_e164,
      'display_name',u.display_name,'status',r.status
    ) ORDER BY r.requested_at)
    FROM private.manual_password_reset_requests r
    JOIN public.users u ON u.id=r.user_id
    WHERE r.status='pending' AND u.status='active' AND u.deleted_at IS NULL
  ),'[]'::jsonb);
END;
$$;
REVOKE ALL ON FUNCTION private.list_manual_password_reset_requests() FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.list_manual_password_reset_requests() TO authenticated;
CREATE OR REPLACE FUNCTION public.list_manual_password_reset_requests()
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.list_manual_password_reset_requests(); $$;
REVOKE ALL ON FUNCTION public.list_manual_password_reset_requests() FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.list_manual_password_reset_requests() TO authenticated;

CREATE OR REPLACE FUNCTION private.get_manual_password_reset_target(p_request_id uuid)
RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
  SELECT jsonb_build_object('request_id',r.id,'user_id',u.id,'auth_user_id',u.auth_user_id,'phone_e164',u.phone_e164)
  FROM private.manual_password_reset_requests r
  JOIN public.users u ON u.id=r.user_id
  WHERE r.id=p_request_id AND r.status='pending' AND u.status='active' AND u.deleted_at IS NULL
  LIMIT 1;
$$;
REVOKE ALL ON FUNCTION private.get_manual_password_reset_target(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.get_manual_password_reset_target(uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.get_manual_password_reset_target(p_request_id uuid)
RETURNS jsonb LANGUAGE sql STABLE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.get_manual_password_reset_target($1); $$;
REVOKE ALL ON FUNCTION public.get_manual_password_reset_target(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.get_manual_password_reset_target(uuid) TO service_role;

CREATE OR REPLACE FUNCTION private.complete_manual_password_reset(p_request_id uuid,p_admin_auth_user_id uuid)
RETURNS void LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE v_admin_id uuid; v_target_user_id uuid; v_org_id uuid;
BEGIN
  SELECT id INTO v_admin_id FROM public.users
    WHERE auth_user_id=p_admin_auth_user_id AND status='active' AND deleted_at IS NULL;
  IF v_admin_id IS NULL OR NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_admin_id AND ur.revoked_at IS NULL AND r.code='platform_admin'
  ) THEN RAISE EXCEPTION 'Platform administrator required' USING ERRCODE='42501'; END IF;
  UPDATE private.manual_password_reset_requests SET status='completed',verified_at=COALESCE(verified_at,now()),
    processed_at=now(),processed_by=v_admin_id
  WHERE id=p_request_id AND status='pending' RETURNING user_id INTO v_target_user_id;
  IF v_target_user_id IS NULL THEN RAISE EXCEPTION 'Pending reset request not found' USING ERRCODE='P0002'; END IF;
  UPDATE public.account_security SET must_change_password=true,password_changed_at=NULL,updated_at=now()
    WHERE user_id=v_target_user_id;
  SELECT organization_id INTO v_org_id FROM public.user_roles
    WHERE user_id=v_target_user_id AND revoked_at IS NULL ORDER BY granted_at LIMIT 1;
  IF v_org_id IS NOT NULL THEN
    INSERT INTO public.audit_log(actor_user_id,organization_id,action,entity_table,entity_id,metadata)
    VALUES(v_admin_id,v_org_id,'account.password_reset_by_admin','users',v_target_user_id::text,
      jsonb_build_object('reset_request_id',p_request_id,'identity_verified_manually',true));
  END IF;
END;
$$;
REVOKE ALL ON FUNCTION private.complete_manual_password_reset(uuid,uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.complete_manual_password_reset(uuid,uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.complete_manual_password_reset(p_request_id uuid,p_admin_auth_user_id uuid)
RETURNS void LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.complete_manual_password_reset($1,$2); $$;
REVOKE ALL ON FUNCTION public.complete_manual_password_reset(uuid,uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.complete_manual_password_reset(uuid,uuid) TO service_role;

CREATE OR REPLACE FUNCTION private.complete_email_password_recovery(p_auth_user_id uuid)
RETURNS void LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
  IF p_auth_user_id IS NULL OR NOT EXISTS (
    SELECT 1 FROM auth.users au WHERE au.id=p_auth_user_id
  ) THEN RAISE EXCEPTION 'Recovery identity not found' USING ERRCODE='42501'; END IF;
  UPDATE public.account_security a
  SET must_change_password=false,password_changed_at=now(),updated_at=now()
  FROM public.users u,auth.users au
  WHERE a.user_id=u.id AND u.auth_user_id=au.id AND au.id=p_auth_user_id
    AND u.status='active' AND u.deleted_at IS NULL AND au.updated_at>a.created_at;
  IF NOT FOUND THEN RAISE EXCEPTION 'Password recovery could not be finalized' USING ERRCODE='42501'; END IF;
END;
$$;
REVOKE ALL ON FUNCTION private.complete_email_password_recovery(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.complete_email_password_recovery(uuid) TO service_role;
CREATE OR REPLACE FUNCTION public.complete_email_password_recovery(p_auth_user_id uuid)
RETURNS void LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = ''
AS $$ SELECT private.complete_email_password_recovery($1); $$;
REVOKE ALL ON FUNCTION public.complete_email_password_recovery(uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.complete_email_password_recovery(uuid) TO service_role;

COMMIT;
