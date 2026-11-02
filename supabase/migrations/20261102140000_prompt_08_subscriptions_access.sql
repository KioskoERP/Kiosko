-- Kiosko Prompt 0.8 — subscription access, manual payment review, 24h provisional access and gift budget.
-- PREPARED ONLY. Apply to a disposable PostgreSQL 17 database after migrations 0.2–0.7.
BEGIN;

ALTER TABLE public.subscriptions
  ADD COLUMN IF NOT EXISTS grace_days integer NOT NULL DEFAULT 7,
  ADD COLUMN IF NOT EXISTS access_period_anchor_at timestamptz,
  ADD COLUMN IF NOT EXISTS pending_plan_id uuid REFERENCES public.plans(id) ON DELETE RESTRICT,
  ADD COLUMN IF NOT EXISTS pending_plan_effective_at timestamptz;
-- Prompt 0.3 introduced a nullable subscription grace column. Backfill it before
-- enforcing one canonical, non-null value for Android snapshots and server gates.
UPDATE public.subscriptions
SET grace_days = CASE
  WHEN lower(trim(COALESCE(tier_code,''))) IN ('reseau','réseau','network') THEN 14
  ELSE 7
END
WHERE grace_days IS NULL;
ALTER TABLE public.subscriptions ALTER COLUMN grace_days SET DEFAULT 7;
ALTER TABLE public.subscriptions ALTER COLUMN grace_days SET NOT NULL;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_grace_days_range') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_grace_days_range CHECK (grace_days BETWEEN 0 AND 90);
  END IF;
END $$;

DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_pending_downgrade_pair') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_pending_downgrade_pair
      CHECK ((pending_plan_id IS NULL AND pending_plan_effective_at IS NULL)
          OR (pending_plan_id IS NOT NULL AND pending_plan_effective_at IS NOT NULL));
  END IF;
END $$;

-- Payment claims are declarations only. A customer action never confirms a payment or activates a subscription.
CREATE TABLE IF NOT EXISTS public.subscription_payment_claims (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  subscription_id uuid NOT NULL REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  outlet_id uuid,
  app public.kiosko_app_key NOT NULL,
  requested_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  payment_reference text NOT NULL UNIQUE,
  provider text NOT NULL CHECK (provider IN ('om','momo')),
  transaction_reference text NOT NULL,
  amount_xaf bigint NOT NULL CHECK (amount_xaf > 0),
  term_months integer NOT NULL DEFAULT 1 CHECK (term_months IN (1,3,6,12)),
  claim_kind text NOT NULL DEFAULT 'renewal' CHECK (claim_kind IN ('renewal','upgrade')),
  target_plan_id uuid REFERENCES public.plans(id) ON DELETE RESTRICT,
  days_remaining integer CHECK (days_remaining BETWEEN 0 AND 366),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','approved','rejected','expired')),
  customer_note text,
  admin_note text,
  decided_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  decided_at timestamptz,
  expires_at timestamptz NOT NULL DEFAULT (now() + interval '7 days'),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT subscription_payment_claims_scope_fk FOREIGN KEY (organization_id,outlet_id)
    REFERENCES public.outlets(organization_id,id) ON DELETE RESTRICT,
  CONSTRAINT subscription_payment_claims_kind_consistent CHECK (
    (claim_kind='renewal' AND target_plan_id IS NULL AND days_remaining IS NULL)
    OR (claim_kind='upgrade' AND target_plan_id IS NOT NULL AND days_remaining IS NOT NULL AND term_months=1)
  ),
  CONSTRAINT subscription_payment_claims_decision_consistent CHECK (
    (status='pending' AND decided_by IS NULL AND decided_at IS NULL)
    OR (status='expired' AND decided_by IS NULL AND decided_at IS NOT NULL)
    OR (status IN ('approved','rejected') AND decided_by IS NOT NULL AND decided_at IS NOT NULL)
  )
);
CREATE UNIQUE INDEX IF NOT EXISTS subscription_payment_claims_provider_tx_uq
  ON public.subscription_payment_claims(provider, lower(trim(transaction_reference))) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS subscription_payment_claims_scope_status_idx
  ON public.subscription_payment_claims(organization_id,app,status,created_at DESC) WHERE deleted_at IS NULL;
ALTER TABLE public.subscription_payment_claims ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.subscription_payment_claims FROM PUBLIC, anon, authenticated;

-- One 24-hour provisional grant per subscription billing period, protected by a unique key.
CREATE TABLE IF NOT EXISTS public.subscription_provisional_access (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  subscription_id uuid NOT NULL REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  period_anchor_at timestamptz NOT NULL,
  granted_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  granted_at timestamptz NOT NULL DEFAULT now(),
  valid_until timestamptz NOT NULL,
  UNIQUE(subscription_id,period_anchor_at),
  CHECK (valid_until > granted_at AND valid_until <= granted_at + interval '24 hours')
);
ALTER TABLE public.subscription_provisional_access ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.subscription_provisional_access FROM PUBLIC, anon, authenticated;

-- Gift budget is locked in the transaction that reserves a promotion, preventing concurrent over-allocation.
CREATE TABLE IF NOT EXISTS private.subscription_gift_budgets (
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  calendar_year integer NOT NULL CHECK(calendar_year BETWEEN 2020 AND 2200),
  reserved_months integer NOT NULL DEFAULT 0 CHECK(reserved_months >= 0),
  consumed_months integer NOT NULL DEFAULT 0 CHECK(consumed_months >= 0),
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY(organization_id,calendar_year),
  CHECK(reserved_months + consumed_months <= 3)
);
CREATE TABLE IF NOT EXISTS public.subscription_offer_reservations (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  claim_id uuid NOT NULL UNIQUE REFERENCES public.subscription_payment_claims(id) ON DELETE RESTRICT,
  subscription_id uuid NOT NULL REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  calendar_year integer NOT NULL,
  months integer NOT NULL CHECK(months BETWEEN 1 AND 3),
  purpose text NOT NULL CHECK(purpose IN ('welcome','referral','promo','administrator')),
  state text NOT NULL DEFAULT 'reserved' CHECK(state IN ('reserved','consumed','released')),
  reserved_until timestamptz NOT NULL,
  consumed_at timestamptz,
  released_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK ((state='reserved' AND consumed_at IS NULL AND released_at IS NULL)
      OR (state='consumed' AND consumed_at IS NOT NULL AND released_at IS NULL)
      OR (state='released' AND released_at IS NOT NULL AND consumed_at IS NULL))
);
ALTER TABLE public.subscription_offer_reservations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.subscription_offer_reservations FROM PUBLIC, anon, authenticated;
REVOKE ALL ON TABLE private.subscription_gift_budgets FROM PUBLIC, anon, authenticated;

-- Single source of truth for the server and edge workers: same status set, start boundary,
-- per-subscription grace_days and inclusive `expires_at + grace_days >= p_at` boundary as Android.
CREATE OR REPLACE FUNCTION private.subscription_access_allowed(p_subscription_id uuid, p_at timestamptz DEFAULT statement_timestamp())
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT EXISTS (
    SELECT 1 FROM public.subscriptions s
    WHERE s.id=p_subscription_id AND s.deleted_at IS NULL
      AND s.status::text IN ('active','trialing','past_due','expired')
      AND s.starts_at IS NOT NULL AND s.starts_at <= p_at
      AND (
        s.expires_at + make_interval(days => COALESCE(s.grace_days,0)) >= p_at
        OR EXISTS (
          SELECT 1 FROM public.subscription_provisional_access pa
          WHERE pa.subscription_id=s.id AND pa.valid_until >= p_at
        )
      )
  );
$$;
REVOKE ALL ON FUNCTION private.subscription_access_allowed(uuid,timestamptz) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.subscription_access_allowed(uuid,timestamptz) TO service_role;

-- Exposed-schema wrapper for the Edge dispatcher. It is executable by service_role only.
CREATE OR REPLACE FUNCTION public.internal_subscription_access_allowed(p_subscription_id uuid, p_at timestamptz DEFAULT statement_timestamp())
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
  SELECT private.subscription_access_allowed(p_subscription_id,p_at);
$$;
REVOKE ALL ON FUNCTION public.internal_subscription_access_allowed(uuid,timestamptz) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.internal_subscription_access_allowed(uuid,timestamptz) TO service_role;

-- Authenticated clients obtain the exact server snapshot used by Android's local gate,
-- including a provisional grant created on another device. The grant table remains private.
CREATE OR REPLACE FUNCTION public.subscription_get_access_snapshot(p_subscription_id uuid)
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_sub public.subscriptions%ROWTYPE; v_provisional timestamptz;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=p_subscription_id AND deleted_at IS NULL;
  IF NOT FOUND THEN RAISE EXCEPTION 'Subscription not found' USING ERRCODE='P0002'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur
    WHERE ur.user_id=v_actor AND ur.organization_id=v_sub.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_sub.outlet_id)
  ) THEN RAISE EXCEPTION 'Subscription access denied' USING ERRCODE='42501'; END IF;
  SELECT max(pa.valid_until) INTO v_provisional FROM public.subscription_provisional_access pa
    WHERE pa.subscription_id=v_sub.id AND pa.valid_until >= statement_timestamp();
  RETURN jsonb_build_object(
    'subscription_id',v_sub.id,'app',v_sub.app,'status',v_sub.status,
    'starts_at',v_sub.starts_at,'expires_at',v_sub.expires_at,
    'grace_days',v_sub.grace_days,'capture_limit_days',60,
    'provisional_access_until',v_provisional,'server_time',statement_timestamp()
  );
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_get_access_snapshot(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_get_access_snapshot(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.subscription_submit_payment_claim(
  p_subscription_id uuid, p_provider text, p_transaction_reference text, p_amount_xaf bigint,
  p_payment_reference text, p_term_months integer DEFAULT 1, p_customer_note text DEFAULT NULL,
  p_claim_kind text DEFAULT 'renewal', p_target_plan_id uuid DEFAULT NULL, p_days_remaining integer DEFAULT NULL
) RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_sub public.subscriptions%ROWTYPE; v_plan public.plans%ROWTYPE; v_current_plan public.plans%ROWTYPE;
  v_claim_id uuid; v_reference text; v_expected_amount bigint; v_days_remaining integer;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  IF p_provider IS NULL OR p_provider NOT IN ('om','momo') OR NULLIF(trim(p_transaction_reference),'') IS NULL OR p_amount_xaf IS NULL OR p_amount_xaf<=0
     OR p_term_months IS NULL OR p_term_months NOT IN (1,3,6,12) OR NULLIF(trim(p_payment_reference),'') IS NULL
     OR p_claim_kind IS NULL OR p_claim_kind NOT IN ('renewal','upgrade')
     OR (p_claim_kind='renewal' AND (p_target_plan_id IS NOT NULL OR p_days_remaining IS NOT NULL))
     OR (p_claim_kind='upgrade' AND (p_target_plan_id IS NULL OR p_term_months<>1))
     OR p_payment_reference !~ '^KSK-[A-Z0-9_]+-[A-HJ-NP-Z2-9]{10}$' THEN
    RAISE EXCEPTION 'Invalid payment declaration' USING ERRCODE='22023';
  END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=p_subscription_id AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Subscription not found' USING ERRCODE='P0002'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_sub.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_sub.outlet_id)
      AND r.code IN ('owner','mother_account','org_admin','manager')
  ) THEN RAISE EXCEPTION 'Payment claim access denied' USING ERRCODE='42501'; END IF;
  v_reference := upper(trim(p_payment_reference));
  IF split_part(v_reference,'-',2) <> upper(v_sub.app::text) THEN
    RAISE EXCEPTION 'Payment reference belongs to a different application' USING ERRCODE='22023';
  END IF;
  SELECT * INTO v_current_plan FROM public.plans p
    WHERE p.id=v_sub.plan_id AND p.active=true AND p.deleted_at IS NULL
      AND (p.app IS NULL OR p.app=v_sub.app);
  IF NOT FOUND THEN RAISE EXCEPTION 'Current active plan is missing' USING ERRCODE='23514'; END IF;
  IF p_claim_kind='upgrade' THEN
    -- Never trust client-supplied remaining days: derive the prorata from the locked
    -- subscription row and the database clock to prevent underpayment by tampering.
    IF v_sub.status::text NOT IN ('active','trialing') OR v_sub.expires_at IS NULL OR v_sub.expires_at <= statement_timestamp() THEN
      RAISE EXCEPTION 'Only a current, unexpired subscription can be upgraded' USING ERRCODE='23514';
    END IF;
    v_days_remaining := LEAST(366, GREATEST(0,ceil(extract(epoch FROM (v_sub.expires_at - statement_timestamp())) / 86400)::integer));
    SELECT * INTO v_plan FROM public.plans p
      WHERE p.id=p_target_plan_id AND p.active=true AND p.deleted_at IS NULL
        AND (p.app IS NULL OR p.app=v_sub.app);
    IF NOT FOUND OR v_plan.price_xaf<=v_current_plan.price_xaf THEN
      RAISE EXCEPTION 'Upgrade target must be a higher-priced active plan for the same application' USING ERRCODE='22023';
    END IF;
    v_expected_amount := greatest(100,ceil(((v_plan.price_xaf-v_current_plan.price_xaf)::numeric*v_days_remaining)/30)::bigint);
  ELSE
    v_plan := v_current_plan;
    v_expected_amount := CASE p_term_months
      WHEN 1 THEN v_plan.price_xaf
      WHEN 3 THEN floor((v_plan.price_xaf::numeric * 3 * 0.90) / 100)::bigint * 100
      WHEN 6 THEN v_plan.price_xaf * 5
      WHEN 12 THEN v_plan.price_xaf * 10
    END;
  END IF;
  IF p_amount_xaf <> v_expected_amount THEN
    RAISE EXCEPTION 'Declared amount does not match the configured plan price or prorata' USING ERRCODE='22023';
  END IF;
  INSERT INTO public.subscription_payment_claims(
    subscription_id,organization_id,outlet_id,app,requested_by,payment_reference,provider,transaction_reference,
    amount_xaf,term_months,claim_kind,target_plan_id,days_remaining,customer_note
  ) VALUES (
    v_sub.id,v_sub.organization_id,v_sub.outlet_id,v_sub.app::public.kiosko_app_key,v_actor,v_reference,p_provider,
    trim(p_transaction_reference),p_amount_xaf,p_term_months,p_claim_kind,p_target_plan_id,CASE WHEN p_claim_kind='upgrade' THEN v_days_remaining ELSE NULL END,NULLIF(trim(p_customer_note),'')
  ) RETURNING id INTO v_claim_id;
  RETURN jsonb_build_object('claim_id',v_claim_id,'payment_reference',v_reference,'status','pending',
    'message','Declaration received; manual administrator review is required.');
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_submit_payment_claim(uuid,text,text,bigint,text,integer,text,text,uuid,integer) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_submit_payment_claim(uuid,text,text,bigint,text,integer,text,text,uuid,integer) TO authenticated;

CREATE OR REPLACE FUNCTION public.subscription_reserve_offer(
  p_claim_id uuid, p_months integer, p_purpose text, p_reserved_until timestamptz DEFAULT (now() + interval '7 days')
) RETURNS uuid LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_claim public.subscription_payment_claims%ROWTYPE; v_budget private.subscription_gift_budgets%ROWTYPE; v_id uuid; v_year integer;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  IF p_months IS NULL OR p_months NOT BETWEEN 1 AND 3 OR p_purpose IS NULL OR p_purpose IS NULL OR p_purpose NOT IN ('welcome','referral','promo','administrator') OR p_reserved_until IS NULL OR p_reserved_until<=now()
     OR (p_purpose IN ('welcome','referral') AND p_months <> 1)
     OR p_reserved_until > now() + interval '7 days' THEN
    RAISE EXCEPTION 'Invalid offer reservation' USING ERRCODE='22023';
  END IF;
  SELECT * INTO v_claim FROM public.subscription_payment_claims WHERE id=p_claim_id AND status='pending' FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Pending payment claim not found' USING ERRCODE='P0002'; END IF;
  IF p_purpose IN ('referral','promo') THEN
    RAISE EXCEPTION 'Referral and promo reservations require verified referral linkage or promo-code validation; fail closed' USING ERRCODE='23514';
  END IF;
  IF v_claim.claim_kind <> 'renewal' THEN RAISE EXCEPTION 'Offers may only be reserved against renewals' USING ERRCODE='23514'; END IF;
  IF p_purpose='welcome' AND NOT EXISTS (
    SELECT 1 FROM public.subscriptions s WHERE s.id=v_claim.subscription_id
      AND now() >= s.expires_at AND now() <= s.expires_at + interval '48 hours'
  ) THEN RAISE EXCEPTION 'Welcome offer is valid only within 48 hours after expiry' USING ERRCODE='23514'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_claim.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_claim.outlet_id)
      AND r.code IN ('owner','mother_account','org_admin','manager')
  ) THEN RAISE EXCEPTION 'Offer reservation access denied' USING ERRCODE='42501'; END IF;
  v_year := extract(year FROM (now() AT TIME ZONE 'Africa/Douala'))::integer;
  INSERT INTO private.subscription_gift_budgets(organization_id,calendar_year) VALUES(v_claim.organization_id,v_year)
    ON CONFLICT(organization_id,calendar_year) DO NOTHING;
  SELECT * INTO v_budget FROM private.subscription_gift_budgets
    WHERE organization_id=v_claim.organization_id AND calendar_year=v_year FOR UPDATE;
  IF v_budget.consumed_months + v_budget.reserved_months + p_months > 3 THEN
    RAISE EXCEPTION 'Annual gift allowance of three months exceeded' USING ERRCODE='23514';
  END IF;
  UPDATE private.subscription_gift_budgets SET reserved_months=reserved_months+p_months,updated_at=now()
    WHERE organization_id=v_claim.organization_id AND calendar_year=v_year;
  INSERT INTO public.subscription_offer_reservations(claim_id,subscription_id,organization_id,calendar_year,months,purpose,reserved_until)
  VALUES(p_claim_id,v_claim.subscription_id,v_claim.organization_id,v_year,p_months,p_purpose,p_reserved_until)
  RETURNING id INTO v_id;
  RETURN v_id;
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_reserve_offer(uuid,integer,text,timestamptz) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_reserve_offer(uuid,integer,text,timestamptz) TO authenticated;

CREATE OR REPLACE FUNCTION public.subscription_grant_provisional_access(p_subscription_id uuid)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_sub public.subscriptions%ROWTYPE; v_anchor timestamptz; v_until timestamptz; v_id uuid;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=p_subscription_id AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Subscription not found' USING ERRCODE='P0002'; END IF;
  IF v_sub.status::text NOT IN ('active','trialing','past_due','expired') OR v_sub.starts_at IS NULL OR v_sub.starts_at > now()
     OR v_sub.expires_at IS NULL OR now() <= v_sub.expires_at + make_interval(days => v_sub.grace_days) THEN
    RAISE EXCEPTION 'Provisional access is not available for this subscription state' USING ERRCODE='23514';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_sub.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_sub.outlet_id)
      AND r.code IN ('owner','mother_account','org_admin','manager')
  ) THEN RAISE EXCEPTION 'Provisional access request denied' USING ERRCODE='42501'; END IF;
  v_anchor := COALESCE(v_sub.access_period_anchor_at,v_sub.expires_at);
  v_until := now() + interval '24 hours';
  INSERT INTO public.subscription_provisional_access(subscription_id,period_anchor_at,granted_by,valid_until)
  VALUES(v_sub.id,v_anchor,v_actor,v_until) ON CONFLICT(subscription_id,period_anchor_at) DO NOTHING
  RETURNING id INTO v_id;
  IF v_id IS NULL THEN RETURN jsonb_build_object('granted',false,'reason','already_used_this_period'); END IF;
  RETURN jsonb_build_object('granted',true,'valid_until',v_until);
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_grant_provisional_access(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_grant_provisional_access(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.subscription_review_payment_claim(
  p_claim_id uuid, p_approve boolean, p_admin_note text DEFAULT NULL
) RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_claim public.subscription_payment_claims%ROWTYPE; v_sub public.subscriptions%ROWTYPE; v_target public.plans%ROWTYPE;
  v_paid_months integer; v_offer public.subscription_offer_reservations%ROWTYPE; v_new_expiry timestamptz;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_claim FROM public.subscription_payment_claims WHERE id=p_claim_id AND status='pending' AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Pending payment claim not found' USING ERRCODE='P0002'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_claim.organization_id AND ur.revoked_at IS NULL
      AND r.code IN ('owner','mother_account','org_admin')
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_claim.outlet_id)
  ) THEN RAISE EXCEPTION 'Administrator review required' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=v_claim.subscription_id FOR UPDATE;
  IF p_approve THEN
    IF v_claim.claim_kind='upgrade' THEN
      SELECT * INTO v_target FROM public.plans WHERE id=v_claim.target_plan_id AND active=true AND deleted_at IS NULL
        AND (app IS NULL OR app=v_sub.app);
      IF NOT FOUND THEN RAISE EXCEPTION 'Upgrade target plan is no longer available' USING ERRCODE='23514'; END IF;
      IF EXISTS (SELECT 1 FROM public.subscription_offer_reservations WHERE claim_id=p_claim_id AND state='reserved') THEN
        RAISE EXCEPTION 'Gift months cannot be attached to an upgrade claim' USING ERRCODE='23514';
      END IF;
      v_new_expiry := v_sub.expires_at;
      UPDATE public.subscriptions SET status='active',plan_id=v_target.id,tier_code=v_target.tier_code,updated_at=now()
        WHERE id=v_sub.id;
    ELSE
      PERFORM 1 FROM public.plans WHERE id=v_sub.plan_id AND active=true AND deleted_at IS NULL;
      IF NOT FOUND THEN RAISE EXCEPTION 'Active plan is missing' USING ERRCODE='23514'; END IF;
      v_paid_months := CASE v_claim.term_months WHEN 3 THEN 3 WHEN 6 THEN 5 WHEN 12 THEN 10 ELSE 1 END;
      v_new_expiry := GREATEST(v_sub.expires_at,now()) + make_interval(months=>v_paid_months);
      SELECT * INTO v_offer FROM public.subscription_offer_reservations WHERE claim_id=p_claim_id AND state='reserved' FOR UPDATE;
      IF FOUND THEN
        UPDATE private.subscription_gift_budgets SET reserved_months=reserved_months-v_offer.months,
          consumed_months=consumed_months+v_offer.months,updated_at=now()
          WHERE organization_id=v_offer.organization_id AND calendar_year=v_offer.calendar_year;
        UPDATE public.subscription_offer_reservations SET state='consumed',consumed_at=now() WHERE id=v_offer.id;
        v_new_expiry := v_new_expiry + make_interval(months=>v_offer.months);
      END IF;
      UPDATE public.subscriptions SET status='active',starts_at=COALESCE(starts_at,now()),expires_at=v_new_expiry,
        access_period_anchor_at=v_new_expiry,updated_at=now() WHERE id=v_sub.id;
    END IF;
    UPDATE public.subscription_payment_claims SET status='approved',decided_by=v_actor,decided_at=now(),
      admin_note=NULLIF(trim(p_admin_note),''),updated_at=now() WHERE id=p_claim_id;
    RETURN jsonb_build_object('status','approved','expires_at',v_new_expiry,'manual_review',true);
  ELSE
    SELECT * INTO v_offer FROM public.subscription_offer_reservations WHERE claim_id=p_claim_id AND state='reserved' FOR UPDATE;
    IF FOUND THEN
      UPDATE private.subscription_gift_budgets SET reserved_months=reserved_months-v_offer.months,updated_at=now()
        WHERE organization_id=v_offer.organization_id AND calendar_year=v_offer.calendar_year;
      UPDATE public.subscription_offer_reservations SET state='released',released_at=now() WHERE id=v_offer.id;
    END IF;
    UPDATE public.subscription_payment_claims SET status='rejected',decided_by=v_actor,decided_at=now(),
      admin_note=NULLIF(trim(p_admin_note),''),updated_at=now() WHERE id=p_claim_id;
    RETURN jsonb_build_object('status','rejected','subscription_unchanged',true);
  END IF;
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_review_payment_claim(uuid,boolean,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_review_payment_claim(uuid,boolean,text) TO authenticated;

-- Called by a trusted scheduler/service role. Expired/rejected claims release reservations; no client job can consume the budget.
CREATE OR REPLACE FUNCTION private.subscription_release_expired_offers()
RETURNS integer LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_count integer;
BEGIN
  WITH expired AS (
    UPDATE public.subscription_offer_reservations r SET state='released',released_at=now()
    FROM public.subscription_payment_claims c
    WHERE r.claim_id=c.id AND r.state='reserved'
      AND (r.reserved_until<=now() OR c.expires_at<=now() OR c.status IN ('rejected','expired'))
    RETURNING r.organization_id,r.calendar_year,r.months
  ), totals AS (
    SELECT organization_id,calendar_year,sum(months)::integer months FROM expired GROUP BY organization_id,calendar_year
  )
  UPDATE private.subscription_gift_budgets b SET reserved_months=b.reserved_months-t.months,updated_at=now()
  FROM totals t WHERE b.organization_id=t.organization_id AND b.calendar_year=t.calendar_year;
  GET DIAGNOSTICS v_count = ROW_COUNT;
  UPDATE public.subscription_payment_claims SET status='expired',decided_at=now(),updated_at=now()
    WHERE status='pending' AND expires_at<=now();
  RETURN v_count;
END;
$$;
REVOKE ALL ON FUNCTION private.subscription_release_expired_offers() FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.subscription_release_expired_offers() TO service_role;

-- A downgrade is recorded now but becomes effective only at the current subscription expiry.
CREATE OR REPLACE FUNCTION public.subscription_schedule_downgrade(p_subscription_id uuid,p_target_plan_id uuid)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_sub public.subscriptions%ROWTYPE; v_current public.plans%ROWTYPE; v_target public.plans%ROWTYPE;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=p_subscription_id AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Subscription not found' USING ERRCODE='P0002'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_sub.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_sub.outlet_id)
      AND r.code IN ('owner','mother_account','org_admin')) THEN
    RAISE EXCEPTION 'Subscription administration required' USING ERRCODE='42501';
  END IF;
  SELECT * INTO v_current FROM public.plans WHERE id=v_sub.plan_id AND active=true AND deleted_at IS NULL;
  SELECT * INTO v_target FROM public.plans WHERE id=p_target_plan_id AND active=true AND deleted_at IS NULL
    AND (app IS NULL OR app=v_sub.app);
  IF NOT FOUND OR v_target.price_xaf >= v_current.price_xaf THEN
    RAISE EXCEPTION 'Target plan must be an active lower-priced plan for the same application' USING ERRCODE='22023';
  END IF;
  IF v_sub.expires_at IS NULL OR v_sub.expires_at <= statement_timestamp() THEN
    RAISE EXCEPTION 'A downgrade can only be scheduled before the current expiry' USING ERRCODE='23514';
  END IF;
  UPDATE public.subscriptions SET pending_plan_id=v_target.id,pending_plan_effective_at=v_sub.expires_at,updated_at=now()
    WHERE id=v_sub.id;
  RETURN jsonb_build_object('scheduled',true,'effective_at',v_sub.expires_at,'plan_id',v_target.id);
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_schedule_downgrade(uuid,uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_schedule_downgrade(uuid,uuid) TO authenticated;

-- Trusted scheduler only. Applied in one statement so due downgrades cannot be partially consumed.
CREATE OR REPLACE FUNCTION private.subscription_apply_due_downgrades()
RETURNS integer LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_count integer;
BEGIN
  UPDATE public.subscriptions s SET plan_id=p.id,tier_code=p.tier_code,
    pending_plan_id=NULL,pending_plan_effective_at=NULL,updated_at=statement_timestamp()
  FROM public.plans p
  WHERE s.pending_plan_id=p.id AND s.pending_plan_effective_at<=statement_timestamp()
    AND s.deleted_at IS NULL AND p.active=true AND p.deleted_at IS NULL;
  GET DIAGNOSTICS v_count=ROW_COUNT;
  RETURN v_count;
END;
$$;
REVOKE ALL ON FUNCTION private.subscription_apply_due_downgrades() FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.subscription_apply_due_downgrades() TO service_role;

COMMIT;
