-- Prompt 0.8 corrective migration: verified promo codes and two-sided referrals.
-- PREPARED ONLY. Apply after 20261102140000_prompt_08_subscriptions_access.sql on disposable PostgreSQL 17.
BEGIN;

CREATE TABLE IF NOT EXISTS private.subscription_promo_codes (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  app public.kiosko_app_key,
  months integer NOT NULL CHECK (months BETWEEN 1 AND 3),
  minimum_term_months integer NOT NULL DEFAULT 1 CHECK (minimum_term_months IN (1,3,6,12)),
  active_from timestamptz NOT NULL,
  active_until timestamptz NOT NULL,
  max_redemptions integer NOT NULL CHECK (max_redemptions BETWEEN 1 AND 100000),
  active boolean NOT NULL DEFAULT true,
  created_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (active_until > active_from),
  CHECK (code = upper(trim(code)) AND code ~ '^[A-Z0-9][A-Z0-9_-]{3,31}$')
);

CREATE TABLE IF NOT EXISTS private.subscription_promo_redemptions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  promo_code_id uuid NOT NULL REFERENCES private.subscription_promo_codes(id) ON DELETE RESTRICT,
  claim_id uuid NOT NULL UNIQUE REFERENCES public.subscription_payment_claims(id) ON DELETE RESTRICT,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  months integer NOT NULL CHECK (months BETWEEN 1 AND 3),
  state text NOT NULL DEFAULT 'reserved' CHECK (state IN ('reserved','consumed','released')),
  created_at timestamptz NOT NULL DEFAULT now(),
  decided_at timestamptz,
  UNIQUE (promo_code_id, organization_id),
  CHECK ((state='reserved' AND decided_at IS NULL) OR (state IN ('consumed','released') AND decided_at IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS private.subscription_referral_codes (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  subscription_id uuid NOT NULL UNIQUE REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  app public.kiosko_app_key NOT NULL,
  active boolean NOT NULL DEFAULT true,
  created_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (code = upper(trim(code)) AND code ~ '^[A-Z0-9][A-Z0-9_-]{7,15}$')
);

CREATE TABLE IF NOT EXISTS private.subscription_referral_redemptions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  referral_code_id uuid NOT NULL REFERENCES private.subscription_referral_codes(id) ON DELETE RESTRICT,
  claim_id uuid NOT NULL UNIQUE REFERENCES public.subscription_payment_claims(id) ON DELETE RESTRICT,
  referrer_organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  referrer_subscription_id uuid NOT NULL REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  referee_organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  app public.kiosko_app_key NOT NULL,
  calendar_year integer NOT NULL CHECK (calendar_year BETWEEN 2020 AND 2200),
  state text NOT NULL DEFAULT 'reserved' CHECK (state IN ('reserved','consumed','released')),
  created_at timestamptz NOT NULL DEFAULT now(),
  decided_at timestamptz,
  CHECK (referrer_organization_id <> referee_organization_id),
  CHECK ((state='reserved' AND decided_at IS NULL) OR (state IN ('consumed','released') AND decided_at IS NOT NULL)),
  UNIQUE (referee_organization_id, app)
);

ALTER TABLE private.subscription_promo_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE private.subscription_promo_redemptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE private.subscription_referral_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE private.subscription_referral_redemptions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE private.subscription_promo_codes, private.subscription_promo_redemptions,
  private.subscription_referral_codes, private.subscription_referral_redemptions FROM PUBLIC, anon, authenticated;

-- Only the platform's mother account can issue codes. Client-side roles cannot mint discounts.
CREATE OR REPLACE FUNCTION public.subscription_create_promo_code(
  p_code text,
  p_months integer,
  p_app public.kiosko_app_key,
  p_active_from timestamptz,
  p_active_until timestamptz,
  p_max_redemptions integer,
  p_minimum_term_months integer DEFAULT 1
) RETURNS uuid LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_id uuid; v_code text;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.revoked_at IS NULL AND r.code='mother_account'
  ) THEN RAISE EXCEPTION 'Platform administrator required to issue promo codes' USING ERRCODE='42501'; END IF;
  v_code := upper(trim(COALESCE(p_code,'')));
  IF v_code !~ '^[A-Z0-9][A-Z0-9_-]{3,31}$' OR p_months NOT BETWEEN 1 AND 3
     OR p_active_from IS NULL OR p_active_until IS NULL OR p_active_until<=p_active_from
     OR p_max_redemptions NOT BETWEEN 1 AND 100000 OR p_minimum_term_months NOT IN (1,3,6,12) THEN
    RAISE EXCEPTION 'Invalid promo code configuration' USING ERRCODE='22023';
  END IF;
  INSERT INTO private.subscription_promo_codes(code,app,months,minimum_term_months,active_from,active_until,max_redemptions,created_by)
  VALUES(v_code,p_app,p_months,p_minimum_term_months,p_active_from,p_active_until,p_max_redemptions,v_actor)
  RETURNING id INTO v_id;
  RETURN v_id;
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_create_promo_code(text,integer,public.kiosko_app_key,timestamptz,timestamptz,integer,integer) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_create_promo_code(text,integer,public.kiosko_app_key,timestamptz,timestamptz,integer,integer) TO authenticated;

-- Each paid, active subscription may publish one referral code. Codes are not tied to phone numbers.
CREATE OR REPLACE FUNCTION public.subscription_create_referral_code(p_subscription_id uuid)
RETURNS text LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_actor uuid; v_sub public.subscriptions%ROWTYPE; v_code text; v_existing text;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  SELECT * INTO v_sub FROM public.subscriptions WHERE id=p_subscription_id AND deleted_at IS NULL FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Subscription not found' USING ERRCODE='P0002'; END IF;
  IF v_sub.status::text <> 'active' OR v_sub.expires_at<=now() THEN
    RAISE EXCEPTION 'An active paid subscription is required for a referral code' USING ERRCODE='23514';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_sub.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_sub.outlet_id)
      AND r.code IN ('owner','mother_account','org_admin')
  ) THEN RAISE EXCEPTION 'Subscription owner or administrator required' USING ERRCODE='42501'; END IF;
  SELECT code INTO v_existing FROM private.subscription_referral_codes WHERE subscription_id=v_sub.id AND active=true;
  IF v_existing IS NOT NULL THEN RETURN v_existing; END IF;
  v_code := upper(substr(replace(gen_random_uuid()::text,'-',''),1,10));
  INSERT INTO private.subscription_referral_codes(code,subscription_id,organization_id,app,created_by)
  VALUES(v_code,v_sub.id,v_sub.organization_id,v_sub.app::public.kiosko_app_key,v_actor);
  RETURN v_code;
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_create_referral_code(uuid) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_create_referral_code(uuid) TO authenticated;

-- Reserve only after server validation. A referral reserves one month for each side;
-- the referrer's month is consumed only after an administrator approves the referred payment.
CREATE OR REPLACE FUNCTION public.subscription_reserve_verified_offer(
  p_claim_id uuid,
  p_purpose text,
  p_code text DEFAULT NULL,
  p_reserved_until timestamptz DEFAULT NULL
) RETURNS uuid LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE
  v_actor uuid; v_claim public.subscription_payment_claims%ROWTYPE; v_id uuid; v_months integer := 1;
  v_year integer; v_offer_code text; v_promo private.subscription_promo_codes%ROWTYPE;
  v_ref_code private.subscription_referral_codes%ROWTYPE; v_ref_sub public.subscriptions%ROWTYPE;
  v_ref_org uuid; v_budget record; v_add integer; v_org_ids uuid[]; v_reserved_until timestamptz;
BEGIN
  v_actor := private.current_user_record_id();
  IF v_actor IS NULL THEN RAISE EXCEPTION 'Authentication required' USING ERRCODE='42501'; END IF;
  IF p_purpose IS NULL OR p_purpose NOT IN ('welcome','referral','promo')
     OR (p_reserved_until IS NOT NULL AND (p_reserved_until<=now() OR p_reserved_until>now()+interval '7 days')) THEN
    RAISE EXCEPTION 'Invalid verified offer reservation' USING ERRCODE='22023';
  END IF;
  v_offer_code := upper(trim(COALESCE(p_code,'')));
  IF (p_purpose='welcome' AND v_offer_code<>'') OR (p_purpose IN ('referral','promo') AND v_offer_code='') THEN
    RAISE EXCEPTION 'Offer code is required or must be omitted' USING ERRCODE='22023';
  END IF;
  SELECT * INTO v_claim FROM public.subscription_payment_claims
    WHERE id=p_claim_id AND status='pending' AND deleted_at IS NULL AND expires_at>now() FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'Pending payment claim not found or expired' USING ERRCODE='P0002'; END IF;
  v_reserved_until := COALESCE(p_reserved_until, LEAST(v_claim.expires_at, now()+interval '7 days'));
  IF v_reserved_until<=now() OR v_reserved_until>v_claim.expires_at THEN
    RAISE EXCEPTION 'Offer reservation cannot outlive the payment claim' USING ERRCODE='23514';
  END IF;
  IF v_claim.claim_kind<>'renewal' THEN RAISE EXCEPTION 'Offers may only be reserved against renewal claims' USING ERRCODE='23514'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=v_actor AND ur.organization_id=v_claim.organization_id AND ur.revoked_at IS NULL
      AND (ur.outlet_id IS NULL OR ur.outlet_id IS NOT DISTINCT FROM v_claim.outlet_id)
      AND r.code IN ('owner','mother_account','org_admin','manager')
  ) THEN RAISE EXCEPTION 'Offer reservation access denied' USING ERRCODE='42501'; END IF;

  v_year := extract(year FROM (now() AT TIME ZONE 'Africa/Douala'))::integer;
  IF p_purpose='welcome' THEN
    IF NOT EXISTS (
      SELECT 1 FROM public.subscriptions s WHERE s.id=v_claim.subscription_id
        AND now()>=s.expires_at AND now()<=s.expires_at+interval '48 hours'
    ) THEN RAISE EXCEPTION 'Welcome offer is valid only within 48 hours after expiry' USING ERRCODE='23514'; END IF;
  ELSIF p_purpose='promo' THEN
    SELECT * INTO v_promo FROM private.subscription_promo_codes
      WHERE code=v_offer_code AND active=true FOR UPDATE;
    IF NOT FOUND OR now()<v_promo.active_from OR now()>v_promo.active_until
       OR (v_promo.app IS NOT NULL AND v_promo.app<>v_claim.app)
       OR v_claim.term_months<v_promo.minimum_term_months THEN
      RAISE EXCEPTION 'Promo code is invalid, inactive, out of period or incompatible with this plan' USING ERRCODE='23514';
    END IF;
    IF (SELECT count(*) FROM private.subscription_promo_redemptions
        WHERE promo_code_id=v_promo.id AND state IN ('reserved','consumed'))>=v_promo.max_redemptions
       OR EXISTS (SELECT 1 FROM private.subscription_promo_redemptions
        WHERE promo_code_id=v_promo.id AND organization_id=v_claim.organization_id) THEN
      RAISE EXCEPTION 'Promo code limit reached or already redeemed by this organization' USING ERRCODE='23514';
    END IF;
    v_months := v_promo.months;
  ELSE
    SELECT * INTO v_ref_code FROM private.subscription_referral_codes
      WHERE code=v_offer_code AND active=true FOR UPDATE;
    IF NOT FOUND OR v_ref_code.organization_id=v_claim.organization_id OR v_ref_code.app<>v_claim.app THEN
      RAISE EXCEPTION 'Referral code is invalid or cannot be used by this organization/app' USING ERRCODE='23514';
    END IF;
    SELECT * INTO v_ref_sub FROM public.subscriptions
      WHERE id=v_ref_code.subscription_id AND organization_id=v_ref_code.organization_id
        AND app=v_claim.app AND deleted_at IS NULL FOR UPDATE;
    IF NOT FOUND OR v_ref_sub.status::text <> 'active' OR v_ref_sub.expires_at<=now() THEN
      RAISE EXCEPTION 'Referrer subscription is no longer eligible' USING ERRCODE='23514';
    END IF;
    IF EXISTS (SELECT 1 FROM private.subscription_referral_redemptions
       WHERE referee_organization_id=v_claim.organization_id AND app=v_claim.app) THEN
      RAISE EXCEPTION 'This organization has already used a referral for this application' USING ERRCODE='23514';
    END IF;
    v_ref_org := v_ref_code.organization_id;
  END IF;

  -- Lock both annual budgets in deterministic UUID order to prevent concurrent cap bypass/deadlocks.
  v_org_ids := CASE WHEN v_ref_org IS NULL THEN ARRAY[v_claim.organization_id]
                    ELSE ARRAY[v_claim.organization_id,v_ref_org] END;
  INSERT INTO private.subscription_gift_budgets(organization_id,calendar_year)
    SELECT org_id,v_year FROM unnest(v_org_ids) AS orgs(org_id) ORDER BY org_id
    ON CONFLICT(organization_id,calendar_year) DO NOTHING;
  FOR v_budget IN
    SELECT * FROM private.subscription_gift_budgets
      WHERE organization_id=ANY(v_org_ids) AND calendar_year=v_year
      ORDER BY organization_id FOR UPDATE
  LOOP
    v_add := CASE WHEN v_budget.organization_id=v_claim.organization_id THEN v_months ELSE 1 END;
    IF v_budget.consumed_months+v_budget.reserved_months+v_add>3 THEN
      RAISE EXCEPTION 'Annual gift allowance of three months exceeded for one participant' USING ERRCODE='23514';
    END IF;
    UPDATE private.subscription_gift_budgets SET reserved_months=reserved_months+v_add,updated_at=now()
      WHERE organization_id=v_budget.organization_id AND calendar_year=v_year;
  END LOOP;

  INSERT INTO public.subscription_offer_reservations(
    claim_id,subscription_id,organization_id,calendar_year,months,purpose,reserved_until
  ) VALUES (
    p_claim_id,v_claim.subscription_id,v_claim.organization_id,v_year,v_months,p_purpose,v_reserved_until
  ) RETURNING id INTO v_id;

  IF p_purpose='promo' THEN
    INSERT INTO private.subscription_promo_redemptions(promo_code_id,claim_id,organization_id,months)
    VALUES(v_promo.id,p_claim_id,v_claim.organization_id,v_months);
  ELSIF p_purpose='referral' THEN
    INSERT INTO private.subscription_referral_redemptions(
      referral_code_id,claim_id,referrer_organization_id,referrer_subscription_id,
      referee_organization_id,app,calendar_year
    ) VALUES (
      v_ref_code.id,p_claim_id,v_ref_code.organization_id,v_ref_code.subscription_id,
      v_claim.organization_id,v_claim.app,v_year
    );
  END IF;
  RETURN v_id;
END;
$$;
REVOKE ALL ON FUNCTION public.subscription_reserve_verified_offer(uuid,text,text,timestamptz) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION public.subscription_reserve_verified_offer(uuid,text,text,timestamptz) TO authenticated;

-- Mirror the normal offer lifecycle for promo/referral ledgers. This trigger executes
-- in the same transaction as the human payment decision or trusted expiry cleanup.
CREATE OR REPLACE FUNCTION private.subscription_apply_verified_offer_counterparty()
RETURNS trigger LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_ref private.subscription_referral_redemptions%ROWTYPE; v_ref_sub public.subscriptions%ROWTYPE;
BEGIN
  IF OLD.state<>'reserved' OR NEW.state NOT IN ('consumed','released') THEN RETURN NEW; END IF;

  UPDATE private.subscription_promo_redemptions
    SET state=NEW.state,decided_at=now()
    WHERE claim_id=NEW.claim_id AND state='reserved';

  SELECT * INTO v_ref FROM private.subscription_referral_redemptions
    WHERE claim_id=NEW.claim_id AND state='reserved' FOR UPDATE;
  IF FOUND THEN
    IF NEW.state='consumed' THEN
      SELECT * INTO v_ref_sub FROM public.subscriptions
        WHERE id=v_ref.referrer_subscription_id AND deleted_at IS NULL FOR UPDATE;
      IF NOT FOUND THEN RAISE EXCEPTION 'Referrer subscription no longer exists; payment decision rolled back' USING ERRCODE='23514'; END IF;
      UPDATE public.subscriptions
        SET status='active', starts_at=COALESCE(starts_at,now()),
            expires_at=GREATEST(expires_at,now())+interval '1 month',
            access_period_anchor_at=GREATEST(expires_at,now())+interval '1 month',updated_at=now()
        WHERE id=v_ref_sub.id;
      UPDATE private.subscription_gift_budgets
        SET reserved_months=reserved_months-1,consumed_months=consumed_months+1,updated_at=now()
        WHERE organization_id=v_ref.referrer_organization_id AND calendar_year=v_ref.calendar_year;
      UPDATE private.subscription_referral_redemptions SET state='consumed',decided_at=now() WHERE id=v_ref.id;
    ELSE
      UPDATE private.subscription_gift_budgets SET reserved_months=reserved_months-1,updated_at=now()
        WHERE organization_id=v_ref.referrer_organization_id AND calendar_year=v_ref.calendar_year;
      UPDATE private.subscription_referral_redemptions SET state='released',decided_at=now() WHERE id=v_ref.id;
    END IF;
  END IF;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.subscription_apply_verified_offer_counterparty() FROM PUBLIC,anon,authenticated;
DROP TRIGGER IF EXISTS subscription_verified_offer_lifecycle ON public.subscription_offer_reservations;
CREATE TRIGGER subscription_verified_offer_lifecycle
AFTER UPDATE OF state ON public.subscription_offer_reservations
FOR EACH ROW EXECUTE FUNCTION private.subscription_apply_verified_offer_counterparty();

COMMIT;
