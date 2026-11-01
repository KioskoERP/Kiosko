-- Kiosko Prompt 0.2 — subscriptions, payments, promotion and commissions.
-- PREPARED ONLY: do not apply to Supabase in Prompt 0.2.
-- Existing plans/subscriptions/payment_records are extended or retained for compatibility.
BEGIN;

ALTER TABLE public.plans
  ADD COLUMN IF NOT EXISTS app public.kiosko_app_key,
  ADD COLUMN IF NOT EXISTS tier_code text NOT NULL DEFAULT 'standard',
  ADD COLUMN IF NOT EXISTS duration_days integer NOT NULL DEFAULT 30,
  ADD COLUMN IF NOT EXISTS features jsonb NOT NULL DEFAULT '{}'::jsonb,
  ADD COLUMN IF NOT EXISTS price_xaf bigint,
  ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now(),
  ADD COLUMN IF NOT EXISTS deleted_at timestamptz;

UPDATE public.plans SET price_xaf = price_minor WHERE price_xaf IS NULL;
ALTER TABLE public.plans ALTER COLUMN price_xaf SET DEFAULT 0;
ALTER TABLE public.plans ALTER COLUMN price_xaf SET NOT NULL;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.plans'::regclass AND conname='plans_duration_days_positive') THEN
    ALTER TABLE public.plans ADD CONSTRAINT plans_duration_days_positive CHECK (duration_days > 0);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.plans'::regclass AND conname='plans_price_xaf_nonnegative') THEN
    ALTER TABLE public.plans ADD CONSTRAINT plans_price_xaf_nonnegative CHECK (price_xaf >= 0);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.plans'::regclass AND conname='plans_tier_code_nonblank') THEN
    ALTER TABLE public.plans ADD CONSTRAINT plans_tier_code_nonblank CHECK (length(trim(tier_code)) > 0);
  END IF;
END $$;

-- Keep the historical price_minor field synchronized with the canonical XAF field.
CREATE OR REPLACE FUNCTION public.sync_plan_price_columns()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = pg_catalog
AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.price_xaf IS NULL THEN
      NEW.price_xaf := NEW.price_minor;
    ELSIF NEW.price_minor IS DISTINCT FROM NEW.price_xaf THEN
      IF NEW.price_xaf = 0 AND NEW.price_minor <> 0 THEN
        NEW.price_xaf := NEW.price_minor;
      ELSE
        NEW.price_minor := NEW.price_xaf;
      END IF;
    END IF;
  ELSE
    IF NEW.price_xaf IS DISTINCT FROM OLD.price_xaf
       AND NEW.price_minor IS DISTINCT FROM OLD.price_minor
       AND NEW.price_xaf IS DISTINCT FROM NEW.price_minor THEN
      RAISE EXCEPTION 'Set only one of price_xaf or legacy price_minor per update';
    ELSIF NEW.price_xaf IS DISTINCT FROM OLD.price_xaf THEN
      NEW.price_minor := NEW.price_xaf;
    ELSIF NEW.price_minor IS DISTINCT FROM OLD.price_minor THEN
      NEW.price_xaf := NEW.price_minor;
    END IF;
  END IF;
  RETURN NEW;
END;
$$;
CREATE TRIGGER plans_sync_price_columns
  BEFORE INSERT OR UPDATE OF price_xaf, price_minor ON public.plans
  FOR EACH ROW EXECUTE FUNCTION public.sync_plan_price_columns();

ALTER TABLE public.subscriptions
  ADD COLUMN IF NOT EXISTS client_id uuid REFERENCES public.clients(id) ON DELETE RESTRICT,
  ADD COLUMN IF NOT EXISTS app public.kiosko_app_key,
  ADD COLUMN IF NOT EXISTS tier_code text NOT NULL DEFAULT 'standard',
  ADD COLUMN IF NOT EXISTS auto_renew boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS created_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS expires_at timestamptz,
  ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now(),
  ADD COLUMN IF NOT EXISTS deleted_at timestamptz,
  ADD CONSTRAINT subscriptions_org_client_fk FOREIGN KEY (organization_id, client_id)
    REFERENCES public.clients(organization_id, id) ON DELETE RESTRICT;

UPDATE public.subscriptions SET expires_at = ends_at WHERE expires_at IS NULL AND ends_at IS NOT NULL;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_dates_ordered') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_dates_ordered
      CHECK (ends_at IS NULL OR ends_at > starts_at);
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_tier_code_nonblank') THEN
    ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_tier_code_nonblank CHECK (length(trim(tier_code)) > 0);
  END IF;
END $$;
-- Expand the existing status vocabulary without replacing the deployed column.
ALTER TABLE public.subscriptions DROP CONSTRAINT IF EXISTS subscriptions_status_check;
ALTER TABLE public.subscriptions ADD CONSTRAINT subscriptions_status_check
  CHECK (status IN ('pending','trialing','active','past_due','expired','cancelled','suspended'));

CREATE OR REPLACE FUNCTION public.sync_subscription_expiry_columns()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = pg_catalog
AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.expires_at IS NULL THEN NEW.expires_at := NEW.ends_at; END IF;
    IF NEW.ends_at IS NULL THEN NEW.ends_at := NEW.expires_at; END IF;
    IF NEW.expires_at IS DISTINCT FROM NEW.ends_at THEN
      NEW.ends_at := NEW.expires_at;
    END IF;
  ELSE
    IF NEW.expires_at IS DISTINCT FROM OLD.expires_at
       AND NEW.ends_at IS DISTINCT FROM OLD.ends_at
       AND NEW.expires_at IS DISTINCT FROM NEW.ends_at THEN
      RAISE EXCEPTION 'Set only one of expires_at or legacy ends_at per update';
    ELSIF NEW.expires_at IS DISTINCT FROM OLD.expires_at THEN
      NEW.ends_at := NEW.expires_at;
    ELSIF NEW.ends_at IS DISTINCT FROM OLD.ends_at THEN
      NEW.expires_at := NEW.ends_at;
    END IF;
  END IF;
  RETURN NEW;
END;
$$;
CREATE TRIGGER subscriptions_sync_expiry_columns
  BEFORE INSERT OR UPDATE OF expires_at, ends_at ON public.subscriptions
  FOR EACH ROW EXECUTE FUNCTION public.sync_subscription_expiry_columns();

CREATE TABLE public.payments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  client_id uuid NOT NULL REFERENCES public.clients(id) ON DELETE RESTRICT,
  subscription_id uuid REFERENCES public.subscriptions(id) ON DELETE SET NULL,
  amount_xaf bigint NOT NULL CHECK (amount_xaf > 0),
  currency char(3) NOT NULL DEFAULT 'XAF' CHECK (currency = 'XAF'),
  provider text NOT NULL,
  provider_transaction_id text,
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','matched','rejected','refunded')),
  paid_at timestamptz,
  received_at timestamptz NOT NULL DEFAULT now(),
  raw_payload_redacted jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT payments_provider_nonblank CHECK (length(trim(provider)) > 0)
);
CREATE UNIQUE INDEX payments_provider_transaction_active_unique
  ON public.payments(provider, provider_transaction_id)
  WHERE provider_transaction_id IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX payments_client_received_idx
  ON public.payments(client_id, received_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX payments_subscription_idx ON public.payments(subscription_id) WHERE subscription_id IS NOT NULL;

CREATE TABLE public.payment_matches (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  payment_id uuid NOT NULL UNIQUE REFERENCES public.payments(id) ON DELETE RESTRICT,
  transaction_id text NOT NULL UNIQUE,
  matched_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  matched_at timestamptz NOT NULL DEFAULT now(),
  match_method text NOT NULL,
  notes text,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT payment_matches_transaction_nonblank CHECK (length(trim(transaction_id)) > 0),
  CONSTRAINT payment_matches_method_nonblank CHECK (length(trim(match_method)) > 0)
);
CREATE INDEX payment_matches_matched_at_idx ON public.payment_matches(matched_at DESC);

CREATE TABLE public.promo_codes (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  discount_type text NOT NULL CHECK (discount_type IN ('percent','fixed_xaf')),
  discount_value bigint NOT NULL CHECK (discount_value > 0),
  starts_at timestamptz,
  expires_at timestamptz,
  max_redemptions integer CHECK (max_redemptions IS NULL OR max_redemptions > 0),
  redemption_count integer NOT NULL DEFAULT 0 CHECK (redemption_count >= 0),
  app public.kiosko_app_key,
  active boolean NOT NULL DEFAULT true,
  created_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT promo_codes_dates_ordered CHECK (expires_at IS NULL OR starts_at IS NULL OR expires_at > starts_at),
  CONSTRAINT promo_codes_percent_max CHECK (discount_type <> 'percent' OR discount_value <= 100),
  CONSTRAINT promo_codes_code_nonblank CHECK (length(trim(code)) > 0)
);
CREATE INDEX promo_codes_active_window_idx ON public.promo_codes(starts_at, expires_at) WHERE active AND deleted_at IS NULL;

CREATE TABLE public.referrals (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  referrer_client_id uuid NOT NULL REFERENCES public.clients(id) ON DELETE RESTRICT,
  referred_client_id uuid NOT NULL UNIQUE REFERENCES public.clients(id) ON DELETE RESTRICT,
  promo_code_id uuid REFERENCES public.promo_codes(id) ON DELETE SET NULL,
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','qualified','rewarded','rejected')),
  qualified_at timestamptz,
  rewarded_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT referrals_no_self_referral CHECK (referrer_client_id <> referred_client_id)
);
CREATE INDEX referrals_referrer_status_idx ON public.referrals(referrer_client_id,status);

CREATE TABLE public.partner_commissions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  partner_id uuid NOT NULL REFERENCES public.partners(id) ON DELETE RESTRICT,
  payment_id uuid NOT NULL REFERENCES public.payments(id) ON DELETE RESTRICT,
  base_amount_xaf bigint NOT NULL CHECK (base_amount_xaf >= 0),
  rate numeric(7,4) NOT NULL CHECK (rate BETWEEN 0 AND 100),
  commission_xaf bigint NOT NULL CHECK (commission_xaf >= 0),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','approved','paid','cancelled')),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  UNIQUE (partner_id,payment_id)
);
CREATE INDEX partner_commissions_partner_status_idx ON public.partner_commissions(partner_id,status);

CREATE TRIGGER plans_set_updated_at BEFORE UPDATE ON public.plans
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER subscriptions_set_updated_at BEFORE UPDATE ON public.subscriptions
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER payments_set_updated_at BEFORE UPDATE ON public.payments
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER promo_codes_set_updated_at BEFORE UPDATE ON public.promo_codes
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER referrals_set_updated_at BEFORE UPDATE ON public.referrals
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER partner_commissions_set_updated_at BEFORE UPDATE ON public.partner_commissions
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

ALTER TABLE public.payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payment_matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.promo_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.referrals ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.partner_commissions ENABLE ROW LEVEL SECURITY;

COMMENT ON TABLE public.payments IS 'Canonical application payment records in integer XAF; payment_records is retained as the legacy table.';
COMMENT ON COLUMN public.payments.raw_payload_redacted IS 'Only an allowlisted, explicitly redacted provider payload; never store raw SMS, PIN, OTP, secrets or full personal data.';
COMMENT ON TABLE public.payment_matches IS 'One-to-one payment reconciliation; unique transaction_id is the final concurrency guard.';
COMMENT ON COLUMN public.subscriptions.expires_at IS 'Canonical expiry alias synchronized with the legacy ends_at column.';
COMMENT ON COLUMN public.plans.price_xaf IS 'Canonical integer XAF amount synchronized with the legacy price_minor column.';

-- Deny API roles until Prompt 0.3 defines least-privilege grants and policies.
REVOKE ALL ON TABLE
  public.payments, public.payment_matches, public.promo_codes, public.referrals,
  public.partner_commissions
FROM anon, authenticated;

COMMIT;
