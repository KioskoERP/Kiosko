-- Kiosko Prompt 0.2 — identity, tenant, access directory and devices.
-- Forward-only addition to the already deployed 20261101 baseline.
-- PREPARED ONLY: this file must not be applied to Supabase in Prompt 0.2.
BEGIN;

CREATE EXTENSION IF NOT EXISTS pgcrypto;

DO $$ BEGIN
  CREATE TYPE public.kiosko_app_key AS ENUM
    ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
  CREATE TYPE public.kiosko_record_status AS ENUM ('active','inactive','suspended','archived');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

CREATE OR REPLACE FUNCTION public.set_updated_at()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = pg_catalog
AS $$
BEGIN
  NEW.updated_at := pg_catalog.now();
  RETURN NEW;
END;
$$;

-- Extend the existing organizations table without replacing its deployed columns.
ALTER TABLE public.organizations
  ADD COLUMN IF NOT EXISTS legal_name text,
  ADD COLUMN IF NOT EXISTS tax_id text,
  ADD COLUMN IF NOT EXISTS status public.kiosko_record_status NOT NULL DEFAULT 'active',
  ADD COLUMN IF NOT EXISTS metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now(),
  ADD COLUMN IF NOT EXISTS deleted_at timestamptz;

DO $$ BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'public.organizations'::regclass
      AND conname = 'organizations_name_nonblank'
  ) THEN
    ALTER TABLE public.organizations
      ADD CONSTRAINT organizations_name_nonblank CHECK (length(trim(name)) > 0);
  END IF;
END $$;

CREATE TABLE public.outlets (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  code text NOT NULL,
  name text NOT NULL,
  address jsonb NOT NULL DEFAULT '{}'::jsonb,
  timezone text NOT NULL DEFAULT 'Africa/Douala',
  status public.kiosko_record_status NOT NULL DEFAULT 'active',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT outlets_code_nonblank CHECK (length(trim(code)) > 0),
  CONSTRAINT outlets_name_nonblank CHECK (length(trim(name)) > 0),
  CONSTRAINT outlets_timezone_nonblank CHECK (length(trim(timezone)) > 0),
  CONSTRAINT outlets_organization_code_unique UNIQUE (organization_id, code),
  CONSTRAINT outlets_organization_id_unique UNIQUE (organization_id, id)
);

-- App-level user directory. profiles remains the legacy Auth profile table;
-- users.auth_user_id links this domain directory to auth.users.
CREATE TABLE public.users (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  auth_user_id uuid UNIQUE REFERENCES auth.users(id) ON DELETE SET NULL,
  email text,
  phone_e164 text,
  display_name text NOT NULL,
  status public.kiosko_record_status NOT NULL DEFAULT 'active',
  created_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  last_sign_in_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT users_contact_required CHECK (
    NULLIF(trim(email), '') IS NOT NULL OR NULLIF(trim(phone_e164), '') IS NOT NULL
  ),
  CONSTRAINT users_phone_e164_format CHECK (
    phone_e164 IS NULL OR phone_e164 ~ '^\+[1-9][0-9]{7,14}$'
  ),
  CONSTRAINT users_display_name_nonblank CHECK (length(trim(display_name)) > 0)
);
CREATE UNIQUE INDEX users_email_active_unique
  ON public.users (lower(email)) WHERE email IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX users_status_active_idx
  ON public.users (status) WHERE deleted_at IS NULL;

CREATE TABLE public.roles (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code text NOT NULL UNIQUE,
  name text NOT NULL,
  description text,
  is_system boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT roles_code_nonblank CHECK (length(trim(code)) > 0),
  CONSTRAINT roles_name_nonblank CHECK (length(trim(name)) > 0)
);

CREATE TABLE public.user_roles (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  role_id uuid NOT NULL REFERENCES public.roles(id) ON DELETE RESTRICT,
  organization_id uuid REFERENCES public.organizations(id) ON DELETE CASCADE,
  outlet_id uuid,
  granted_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  granted_at timestamptz NOT NULL DEFAULT now(),
  revoked_at timestamptz,
  CONSTRAINT user_roles_outlet_requires_organization CHECK (outlet_id IS NULL OR organization_id IS NOT NULL),
  CONSTRAINT user_roles_outlet_same_organization_fk
    FOREIGN KEY (organization_id, outlet_id)
    REFERENCES public.outlets(organization_id, id) ON DELETE CASCADE,
  CONSTRAINT user_roles_revocation_after_grant CHECK (revoked_at IS NULL OR revoked_at >= granted_at)
);
-- Separate partial indexes avoid nullable-scope uniqueness bugs and permit re-grant after revocation.
CREATE UNIQUE INDEX user_roles_global_active_unique
  ON public.user_roles(user_id, role_id)
  WHERE organization_id IS NULL AND outlet_id IS NULL AND revoked_at IS NULL;
CREATE UNIQUE INDEX user_roles_org_active_unique
  ON public.user_roles(user_id, role_id, organization_id)
  WHERE organization_id IS NOT NULL AND outlet_id IS NULL AND revoked_at IS NULL;
CREATE UNIQUE INDEX user_roles_outlet_active_unique
  ON public.user_roles(user_id, role_id, outlet_id)
  WHERE outlet_id IS NOT NULL AND revoked_at IS NULL;
CREATE INDEX user_roles_user_active_idx ON public.user_roles(user_id) WHERE revoked_at IS NULL;
CREATE INDEX user_roles_org_active_idx ON public.user_roles(organization_id) WHERE revoked_at IS NULL;

CREATE TABLE public.devices (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  device_id text NOT NULL,
  fcm_token text,
  apk_signature_sha256 text,
  app public.kiosko_app_key NOT NULL,
  app_version_code bigint NOT NULL CHECK (app_version_code > 0),
  platform text NOT NULL DEFAULT 'android' CHECK (platform = 'android'),
  last_seen_at timestamptz,
  revoked_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT devices_device_id_nonblank CHECK (length(trim(device_id)) > 0),
  CONSTRAINT devices_apk_signature_sha256_format CHECK (
    apk_signature_sha256 IS NULL OR apk_signature_sha256 ~ '^[0-9A-Fa-f]{64}$'
  )
);
CREATE UNIQUE INDEX devices_user_device_app_active_unique
  ON public.devices(user_id, device_id, app)
  WHERE revoked_at IS NULL AND deleted_at IS NULL;
CREATE INDEX devices_user_app_active_idx
  ON public.devices(user_id, app) WHERE revoked_at IS NULL AND deleted_at IS NULL;

CREATE TABLE public.clients (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid REFERENCES public.organizations(id) ON DELETE SET NULL,
  client_code text NOT NULL UNIQUE,
  display_name text NOT NULL,
  phone_e164 text,
  email text,
  created_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  status public.kiosko_record_status NOT NULL DEFAULT 'active',
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT clients_code_nonblank CHECK (length(trim(client_code)) > 0),
  CONSTRAINT clients_display_name_nonblank CHECK (length(trim(display_name)) > 0),
  CONSTRAINT clients_phone_e164_format CHECK (
    phone_e164 IS NULL OR phone_e164 ~ '^\+[1-9][0-9]{7,14}$'
  ),
  CONSTRAINT clients_organization_id_unique UNIQUE (organization_id, id)
);
CREATE INDEX clients_organization_active_idx
  ON public.clients(organization_id) WHERE deleted_at IS NULL;
CREATE INDEX clients_display_name_search_idx
  ON public.clients USING gin (to_tsvector('simple', display_name)) WHERE deleted_at IS NULL;
CREATE INDEX clients_phone_active_idx ON public.clients(phone_e164) WHERE phone_e164 IS NOT NULL AND deleted_at IS NULL;

CREATE TABLE public.client_apps (
  client_id uuid NOT NULL REFERENCES public.clients(id) ON DELETE CASCADE,
  app public.kiosko_app_key NOT NULL,
  enabled boolean NOT NULL DEFAULT true,
  enabled_at timestamptz NOT NULL DEFAULT now(),
  disabled_at timestamptz,
  configured_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  PRIMARY KEY (client_id, app),
  CONSTRAINT client_apps_state_dates_check CHECK (
    (enabled AND disabled_at IS NULL) OR (NOT enabled AND disabled_at IS NOT NULL)
  ),
  CONSTRAINT client_apps_disabled_after_enabled CHECK (disabled_at IS NULL OR disabled_at >= enabled_at)
);
CREATE INDEX client_apps_app_enabled_idx ON public.client_apps(app, enabled);

CREATE TABLE public.sales_reps (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL UNIQUE REFERENCES public.users(id) ON DELETE RESTRICT,
  code text NOT NULL UNIQUE,
  territory text,
  commission_rate numeric(7,4) NOT NULL DEFAULT 0 CHECK (commission_rate BETWEEN 0 AND 100),
  status public.kiosko_record_status NOT NULL DEFAULT 'active',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT sales_reps_code_nonblank CHECK (length(trim(code)) > 0)
);

CREATE TABLE public.partners (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid REFERENCES public.organizations(id) ON DELETE SET NULL,
  code text NOT NULL UNIQUE,
  name text NOT NULL,
  contact jsonb NOT NULL DEFAULT '{}'::jsonb,
  commission_rate numeric(7,4) NOT NULL DEFAULT 0 CHECK (commission_rate BETWEEN 0 AND 100),
  status public.kiosko_record_status NOT NULL DEFAULT 'active',
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT partners_code_nonblank CHECK (length(trim(code)) > 0),
  CONSTRAINT partners_name_nonblank CHECK (length(trim(name)) > 0)
);
CREATE INDEX partners_organization_active_idx ON public.partners(organization_id) WHERE deleted_at IS NULL;

-- updated_at maintenance for all mutable tables touched by this migration.
CREATE TRIGGER organizations_set_updated_at BEFORE UPDATE ON public.organizations
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER outlets_set_updated_at BEFORE UPDATE ON public.outlets
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER users_set_updated_at BEFORE UPDATE ON public.users
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER roles_set_updated_at BEFORE UPDATE ON public.roles
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER devices_set_updated_at BEFORE UPDATE ON public.devices
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER clients_set_updated_at BEFORE UPDATE ON public.clients
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER sales_reps_set_updated_at BEFORE UPDATE ON public.sales_reps
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER partners_set_updated_at BEFORE UPDATE ON public.partners
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

-- New public tables start deny-by-default. Prompt 0.3 will add scoped policies.
ALTER TABLE public.outlets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.clients ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.client_apps ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sales_reps ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.partners ENABLE ROW LEVEL SECURITY;

COMMENT ON TABLE public.users IS 'Application user directory linked to Supabase Auth; profiles is retained as the legacy Auth profile table.';
COMMENT ON TABLE public.client_apps IS 'Administrative entitlement of a client to each of the seven Kiosko applications.';
COMMENT ON TABLE public.user_roles IS 'Role assignment at global, organization or outlet scope; RLS policies are defined in Prompt 0.3.';
COMMENT ON COLUMN public.devices.apk_signature_sha256 IS 'Lower/uppercase hexadecimal SHA-256 certificate fingerprint of the installed private APK.';

-- Deny API roles until Prompt 0.3 defines least-privilege grants and policies.
REVOKE ALL ON TABLE
  public.outlets, public.users, public.roles, public.user_roles, public.devices,
  public.clients, public.client_apps, public.sales_reps, public.partners
FROM anon, authenticated;

COMMIT;
