-- Kiosko Prompt 0.3 — security helpers and row-level security.
-- DEPENDS ON Prompt 0.2 migrations 20261101130000..130200.
-- PREPARED ONLY. Do not apply to the remote Supabase project without explicit authorization.
BEGIN;

CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC, anon;
GRANT USAGE ON SCHEMA private TO authenticated;

-- Future database objects default to no client/API access; each later feature
-- must add explicit least-privilege GRANTs and matching RLS policies.
-- Supabase's enforced Data API defaults apply to objects created by postgres.
-- Revoke API grants from future objects; later feature migrations grant only
-- the exact roles and operations they require.
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
  REVOKE ALL ON TABLES FROM anon, authenticated, service_role;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
  REVOKE ALL ON SEQUENCES FROM anon, authenticated, service_role;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public
  REVOKE ALL ON FUNCTIONS FROM anon, authenticated, service_role;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres
  REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA private
  REVOKE ALL ON FUNCTIONS FROM PUBLIC, anon, authenticated, service_role;

-- Scope subscriptions to a specific outlet when required. A NULL outlet_id means
-- the subscription applies to the whole organization (the parent account).
ALTER TABLE public.plans
  ADD COLUMN IF NOT EXISTS grace_days integer NOT NULL DEFAULT 0;
ALTER TABLE public.subscriptions
  ADD COLUMN IF NOT EXISTS outlet_id uuid,
  ADD COLUMN IF NOT EXISTS grace_days integer,
  ADD COLUMN IF NOT EXISTS payment_acknowledged_at timestamptz,
  ADD COLUMN IF NOT EXISTS payment_acknowledged_by uuid REFERENCES public.users(id) ON DELETE SET NULL;

DO $$ BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='public.plans'::regclass AND conname='plans_grace_days_nonnegative'
  ) THEN
    ALTER TABLE public.plans
      ADD CONSTRAINT plans_grace_days_nonnegative CHECK (grace_days >= 0);
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_grace_days_nonnegative'
  ) THEN
    ALTER TABLE public.subscriptions
      ADD CONSTRAINT subscriptions_grace_days_nonnegative CHECK (grace_days IS NULL OR grace_days >= 0);
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='public.subscriptions'::regclass AND conname='subscriptions_outlet_same_organization_fk'
  ) THEN
    ALTER TABLE public.subscriptions
      ADD CONSTRAINT subscriptions_outlet_same_organization_fk
      FOREIGN KEY (organization_id, outlet_id)
      REFERENCES public.outlets(organization_id, id) ON DELETE RESTRICT;
  END IF;
END $$;

CREATE INDEX IF NOT EXISTS subscriptions_org_app_outlet_expiry_idx
  ON public.subscriptions(organization_id, app, outlet_id, status, expires_at);
CREATE INDEX IF NOT EXISTS subscriptions_payment_recovery_idx
  ON public.subscriptions(organization_id, app, outlet_id)
  WHERE status IN ('pending','past_due','expired');

-- A client can be attached to multiple outlets without exposing all organization
-- clients to a manager. Only parent-account roles can create/remove assignments.
CREATE TABLE IF NOT EXISTS public.client_outlets (
  organization_id uuid NOT NULL,
  client_id uuid NOT NULL,
  outlet_id uuid NOT NULL,
  assigned_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (client_id, outlet_id),
  CONSTRAINT client_outlets_client_scope_fk
    FOREIGN KEY (organization_id, client_id)
    REFERENCES public.clients(organization_id, id) ON DELETE CASCADE,
  CONSTRAINT client_outlets_outlet_scope_fk
    FOREIGN KEY (organization_id, outlet_id)
    REFERENCES public.outlets(organization_id, id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS client_outlets_outlet_client_idx
  ON public.client_outlets(organization_id, outlet_id, client_id);

-- "I have paid" is an acknowledgement/request for review, never a payment
-- confirmation. No transaction reference, PIN, OTP or raw SMS is accepted here.
CREATE TABLE IF NOT EXISTS public.payment_claims (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  subscription_id uuid NOT NULL REFERENCES public.subscriptions(id) ON DELETE RESTRICT,
  organization_id uuid NOT NULL REFERENCES public.organizations(id) ON DELETE RESTRICT,
  client_id uuid REFERENCES public.clients(id) ON DELETE RESTRICT,
  outlet_id uuid,
  app public.kiosko_app_key NOT NULL,
  claimant_user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  status text NOT NULL DEFAULT 'submitted'
    CHECK (status IN ('submitted','reviewed','rejected','withdrawn')),
  first_submitted_at timestamptz NOT NULL DEFAULT now(),
  last_submitted_at timestamptz NOT NULL DEFAULT now(),
  reviewed_at timestamptz,
  reviewed_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  review_note text,
  CONSTRAINT payment_claims_subscription_scope_fk
    FOREIGN KEY (organization_id, outlet_id)
    REFERENCES public.outlets(organization_id, id) ON DELETE RESTRICT
);
CREATE UNIQUE INDEX IF NOT EXISTS payment_claims_one_open_per_subscription_idx
  ON public.payment_claims(subscription_id)
  WHERE status = 'submitted';
CREATE INDEX IF NOT EXISTS payment_claims_admin_queue_idx
  ON public.payment_claims(status, first_submitted_at DESC);

-- Seed the role vocabulary used by RLS. Assignments remain administrative.
INSERT INTO public.roles(code, name, description, is_system) VALUES
  ('platform_admin', 'Administrateur plateforme', 'Accès global aux agrégats et aux informations d’abonnement, jamais aux lignes transactionnelles.', true),
  ('owner', 'Propriétaire', 'Compte propriétaire au niveau de l’organisation; voit ses points de vente.', true),
  ('mother_account', 'Compte mère', 'Compte parent ayant accès à tous les points de vente de son organisation.', true),
  ('org_admin', 'Administrateur organisation', 'Administration limitée à son organisation.', true),
  ('manager', 'Gérant', 'Accès limité au point de vente explicitement attribué.', true),
  ('operator', 'Opérateur', 'Accès opérationnel au point de vente attribué.', true),
  ('viewer', 'Consultation', 'Lecture seule au point de vente attribué.', true),
  ('sales_rep', 'Commercial', 'Aucun accès aux lignes transactionnelles.', true),
  ('partner', 'Partenaire', 'Aucun accès aux lignes transactionnelles.', true)
ON CONFLICT (code) DO NOTHING;

-- Identity mapping: authorization is based on auth.uid() and server-managed
-- user_roles and server-controlled Auth identity mapping; authorization is never read from mutable JWT profile claims.
CREATE INDEX IF NOT EXISTS user_roles_org_outlet_active_idx
  ON public.user_roles(organization_id, outlet_id, user_id)
  WHERE revoked_at IS NULL;

CREATE OR REPLACE FUNCTION private.current_user_record_id()
RETURNS uuid
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT u.id
  FROM public.users AS u
  WHERE u.auth_user_id = (SELECT auth.uid())
    AND u.status = 'active'
    AND u.deleted_at IS NULL
  LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION private.has_global_role(p_role_codes text[])
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.user_roles AS ur
      JOIN public.roles AS r ON r.id = ur.role_id
      WHERE ur.user_id = (SELECT private.current_user_record_id())
        AND ur.organization_id IS NULL
        AND ur.outlet_id IS NULL
        AND ur.revoked_at IS NULL
        AND r.code = ANY (p_role_codes)
    );
$$;

CREATE OR REPLACE FUNCTION private.is_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT private.has_global_role(ARRAY['platform_admin']::text[]));
$$;

CREATE OR REPLACE FUNCTION private.has_org_role(org_id uuid, allowed_roles text[])
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND (
      EXISTS (
        SELECT 1
        FROM public.user_roles AS ur
        JOIN public.roles AS r ON r.id = ur.role_id
        WHERE ur.user_id = (SELECT private.current_user_record_id())
          AND ur.organization_id = org_id
          AND ur.outlet_id IS NULL
          AND ur.revoked_at IS NULL
          AND r.code = ANY (allowed_roles)
      )
      OR EXISTS (
        SELECT 1
        FROM public.organization_members AS om
        WHERE om.organization_id = org_id
          AND om.user_id = (SELECT auth.uid())
          AND (
            om.role = ANY (allowed_roles)
            OR (om.role = 'admin' AND 'org_admin' = ANY (allowed_roles))
          )
      )
    );
$$;

CREATE OR REPLACE FUNCTION private.has_outlet_role(
  p_organization_id uuid,
  p_outlet_id uuid,
  p_role_codes text[]
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND p_organization_id IS NOT NULL
    AND p_outlet_id IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.user_roles AS ur
      JOIN public.roles AS r ON r.id = ur.role_id
      JOIN public.outlets AS o
        ON o.id = ur.outlet_id
       AND o.organization_id = ur.organization_id
      WHERE ur.user_id = (SELECT private.current_user_record_id())
        AND ur.organization_id = p_organization_id
        AND ur.outlet_id = p_outlet_id
        AND ur.revoked_at IS NULL
        AND r.code = ANY (p_role_codes)
    );
$$;

CREATE OR REPLACE FUNCTION private.is_org_member(org_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND (
      EXISTS (
        SELECT 1 FROM public.organization_members AS om
        WHERE om.organization_id = org_id
          AND om.user_id = (SELECT auth.uid())
      )
      OR EXISTS (
        SELECT 1 FROM public.user_roles AS ur
        WHERE ur.organization_id = org_id
          AND ur.user_id = (SELECT private.current_user_record_id())
          AND ur.revoked_at IS NULL
      )
    );
$$;

CREATE OR REPLACE FUNCTION private.can_read_outlet(
  p_organization_id uuid,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT CASE
    WHEN p_organization_id IS NULL THEN false
    WHEN p_outlet_id IS NULL THEN
      (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
    WHEN NOT EXISTS (
      SELECT 1 FROM public.outlets AS o
      WHERE o.id = p_outlet_id AND o.organization_id = p_organization_id
    ) THEN false
    ELSE
      (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
      OR
      (SELECT private.has_outlet_role(
        p_organization_id, p_outlet_id,
        ARRAY['manager','operator','viewer']::text[]
      ))
  END;
$$;

CREATE OR REPLACE FUNCTION private.can_write_outlet(
  p_organization_id uuid,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT CASE
    WHEN p_organization_id IS NULL THEN false
    WHEN p_outlet_id IS NULL THEN
      (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
    WHEN NOT EXISTS (
      SELECT 1 FROM public.outlets AS o
      WHERE o.id = p_outlet_id AND o.organization_id = p_organization_id
    ) THEN false
    ELSE
      (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
      OR
      (SELECT private.has_outlet_role(
        p_organization_id, p_outlet_id, ARRAY['manager','operator']::text[]
      ))
  END;
$$;

CREATE OR REPLACE FUNCTION private.is_sales_or_partner()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.user_roles AS ur
    JOIN public.roles AS r ON r.id = ur.role_id
    WHERE ur.user_id = (SELECT private.current_user_record_id())
      AND ur.revoked_at IS NULL
      AND r.code IN ('sales_rep','partner')
  );
$$;

CREATE OR REPLACE FUNCTION private.has_valid_subscription(
  p_organization_id uuid,
  p_app_code text,
  p_outlet_id uuid DEFAULT NULL
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT p_organization_id IS NOT NULL
    AND p_app_code IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.subscriptions AS s
      JOIN public.plans AS pl ON pl.id = s.plan_id
      WHERE s.organization_id = p_organization_id
        AND s.app::text = p_app_code
        AND s.deleted_at IS NULL
        AND pl.active = true
        AND pl.deleted_at IS NULL
        AND s.starts_at <= now()
        AND (
          (
            s.status IN ('active','trialing')
            AND (
              s.expires_at IS NULL
              OR s.expires_at + make_interval(days => COALESCE(s.grace_days, pl.grace_days, 0)) >= now()
            )
          )
          OR (
            s.status = 'past_due'
            AND s.expires_at IS NOT NULL
            AND s.expires_at + make_interval(days => COALESCE(s.grace_days, pl.grace_days, 0)) >= now()
          )
        )
        AND (
          (p_outlet_id IS NULL AND s.outlet_id IS NULL)
          OR
          (p_outlet_id IS NOT NULL AND (s.outlet_id IS NULL OR s.outlet_id = p_outlet_id))
        )
    );
$$;

CREATE OR REPLACE FUNCTION private.can_access_transaction_scope(
  p_organization_id uuid,
  p_app_code text,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND NOT (SELECT private.is_admin())
    AND NOT (SELECT private.is_sales_or_partner())
    AND (SELECT private.can_read_outlet(p_organization_id, p_outlet_id))
    AND (SELECT private.has_valid_subscription(p_organization_id, p_app_code, p_outlet_id));
$$;

CREATE OR REPLACE FUNCTION private.can_write_transaction_scope(
  p_organization_id uuid,
  p_app_code text,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND NOT (SELECT private.is_admin())
    AND NOT (SELECT private.is_sales_or_partner())
    AND (SELECT private.can_write_outlet(p_organization_id, p_outlet_id))
    AND (SELECT private.has_valid_subscription(p_organization_id, p_app_code, p_outlet_id));
$$;

CREATE OR REPLACE FUNCTION private.has_valid_org_app(
  p_organization_id uuid,
  p_app_code text DEFAULT NULL
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT p_organization_id IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.subscriptions AS s
      WHERE s.organization_id = p_organization_id
        AND (p_app_code IS NULL OR s.app::text = p_app_code)
        AND (SELECT private.can_access_transaction_scope(
          s.organization_id, s.app::text, s.outlet_id
        ))
    );
$$;

CREATE OR REPLACE FUNCTION private.outlet_ids(p_organization_id uuid)
RETURNS uuid[]
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT COALESCE(array_agg(o.id ORDER BY o.id), ARRAY[]::uuid[])
  FROM public.outlets AS o
  WHERE o.organization_id = p_organization_id
    AND (SELECT private.has_valid_org_app(p_organization_id, NULL::text))
    AND (
      (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
      OR
      (SELECT private.has_outlet_role(
        p_organization_id, o.id,
        ARRAY['manager','operator','viewer']::text[]
      ))
    );
$$;

CREATE OR REPLACE FUNCTION private.can_view_subscription(
  p_organization_id uuid,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT private.is_admin())
    OR (
      NOT (SELECT private.is_sales_or_partner())
      AND (
        (SELECT private.has_org_role(
          p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
        ))
        OR (
          p_outlet_id IS NOT NULL
          AND (SELECT private.has_outlet_role(
            p_organization_id, p_outlet_id, ARRAY['manager']::text[]
          ))
        )
      )
    );
$$;

CREATE OR REPLACE FUNCTION private.can_open_payment_screen(
  p_organization_id uuid,
  p_app_code text,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $payment_screen$
  SELECT (SELECT auth.uid()) IS NOT NULL
    AND NOT (SELECT private.is_sales_or_partner())
    AND (
      (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
      OR (
        p_outlet_id IS NOT NULL
        AND (SELECT private.has_outlet_role(
          p_organization_id, p_outlet_id, ARRAY['manager']::text[]
        ))
      )
    )
    AND p_app_code IS NOT NULL
    AND EXISTS (
      SELECT 1
      FROM public.subscriptions AS s
      WHERE s.organization_id = p_organization_id
        AND s.app::text = p_app_code
        AND s.deleted_at IS NULL
        AND s.status NOT IN ('cancelled','suspended')
        AND (
          (p_outlet_id IS NULL AND s.outlet_id IS NULL)
          OR
          (p_outlet_id IS NOT NULL AND (s.outlet_id IS NULL OR s.outlet_id = p_outlet_id))
        )
    );
$payment_screen$;

CREATE OR REPLACE FUNCTION private.can_read_org(p_organization_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT (SELECT private.is_org_member(p_organization_id))
    AND (
      (SELECT private.has_valid_org_app(p_organization_id, NULL::text))
      OR EXISTS (
        SELECT 1
        FROM public.subscriptions AS s
        WHERE s.organization_id = p_organization_id
          AND s.app IS NOT NULL
          AND (SELECT private.can_open_payment_screen(
            s.organization_id, s.app::text, s.outlet_id
          ))
      )
    );
$$;

CREATE OR REPLACE FUNCTION private.can_view_user(
  p_target_user_id uuid,
  p_organization_id uuid,
  p_outlet_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT p_target_user_id = (SELECT private.current_user_record_id())
    OR (
      p_organization_id IS NOT NULL
      AND (SELECT private.has_org_role(
        p_organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
    )
    OR (
      p_organization_id IS NOT NULL
      AND p_outlet_id IS NOT NULL
      AND (SELECT private.has_outlet_role(
        p_organization_id, p_outlet_id, ARRAY['manager']::text[]
      ))
      AND EXISTS (
        SELECT 1
        FROM public.user_roles AS target_ur
        JOIN public.roles AS target_role ON target_role.id = target_ur.role_id
        WHERE target_ur.user_id = p_target_user_id
          AND target_ur.organization_id = p_organization_id
          AND target_ur.outlet_id = p_outlet_id
          AND target_ur.revoked_at IS NULL
          AND target_role.code NOT IN ('owner','mother_account','org_admin','platform_admin')
      )
      AND NOT EXISTS (
        SELECT 1
        FROM public.user_roles AS privileged_ur
        JOIN public.roles AS privileged_role ON privileged_role.id = privileged_ur.role_id
        WHERE privileged_ur.user_id = p_target_user_id
          AND privileged_ur.revoked_at IS NULL
          AND privileged_role.code IN ('owner','mother_account','org_admin','platform_admin')
      ));
$$;

CREATE OR REPLACE FUNCTION private.user_has_active_app(p_app_code text)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.subscriptions AS s
    WHERE (p_app_code IS NULL OR s.app::text = p_app_code)
      AND (SELECT private.can_access_transaction_scope(
        s.organization_id, s.app::text, s.outlet_id
      ))
  );
$$;

CREATE OR REPLACE FUNCTION private.can_view_client(p_client_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $kiosko$
  SELECT EXISTS (
    SELECT 1
    FROM public.clients AS c
    WHERE c.id = p_client_id
      AND c.deleted_at IS NULL
      AND (
        (
          c.organization_id IS NOT NULL
          AND (SELECT private.has_org_role(
            c.organization_id, ARRAY['owner','mother_account','org_admin']::text[]
          ))
          AND (
            (SELECT private.has_valid_org_app(c.organization_id, NULL::text))
            OR EXISTS (
              SELECT 1
              FROM public.subscriptions AS s
              WHERE s.client_id = c.id
                AND s.organization_id = c.organization_id
                AND (SELECT private.can_open_payment_screen(
                  s.organization_id, s.app::text, s.outlet_id
                ))
            )
          )
        )
        OR EXISTS (
          SELECT 1
          FROM public.client_outlets AS co
          WHERE co.client_id = c.id
            AND co.organization_id = c.organization_id
            AND (SELECT private.can_read_outlet(co.organization_id, co.outlet_id))
            AND (
              (SELECT private.has_valid_org_app(c.organization_id, NULL::text))
              OR EXISTS (
                SELECT 1
                FROM public.subscriptions AS s
                WHERE s.client_id = c.id
                  AND s.organization_id = c.organization_id
                  AND s.outlet_id = co.outlet_id
                  AND (SELECT private.can_open_payment_screen(
                    s.organization_id, s.app::text, s.outlet_id
                  ))
              )
            )
        )
      )
  );
$kiosko$;

CREATE OR REPLACE FUNCTION private.owns_device(p_device_id text)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.devices AS d
    WHERE d.device_id = p_device_id
      AND d.user_id = (SELECT private.current_user_record_id())
      AND d.revoked_at IS NULL
      AND d.deleted_at IS NULL
  );
$$;

CREATE OR REPLACE FUNCTION private.can_read_payment(p_payment_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.payments AS p
    JOIN public.subscriptions AS s
      ON s.id = p.subscription_id
     AND s.client_id = p.client_id
    JOIN public.clients AS cl
      ON cl.id = p.client_id
     AND cl.organization_id = s.organization_id
    WHERE p.id = p_payment_id
      AND p.deleted_at IS NULL
      AND (SELECT private.can_access_transaction_scope(
        s.organization_id, s.app::text, s.outlet_id
      ))
  );
$$;

CREATE OR REPLACE FUNCTION private.can_read_legacy_payment(
  p_organization_id uuid,
  p_subscription_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.subscriptions AS s
    WHERE s.id = p_subscription_id
      AND s.organization_id = p_organization_id
      AND (SELECT private.can_access_transaction_scope(
        s.organization_id, s.app::text, s.outlet_id
      ))
  );
$$;

CREATE OR REPLACE FUNCTION private.can_read_audit_org(p_organization_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT NOT (SELECT private.is_sales_or_partner())
    AND (SELECT private.has_org_role(
      p_organization_id, ARRAY['owner','mother_account']::text[]
    ));
$$;


CREATE OR REPLACE FUNCTION private.can_read_support_ticket(
  p_created_by uuid,
  p_assigned_to uuid,
  p_client_id uuid
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT p_created_by = (SELECT private.current_user_record_id())
    OR p_assigned_to = (SELECT private.current_user_record_id())
    OR (
      p_client_id IS NOT NULL
      AND EXISTS (
        SELECT 1 FROM public.clients AS c
        WHERE c.id = p_client_id
          AND c.organization_id IS NOT NULL
          AND (SELECT private.has_org_role(
            c.organization_id, ARRAY['owner','mother_account']::text[]
          ))
      )
    );
$$;

-- RLS policy helper grants: functions are not in an exposed API schema.
REVOKE ALL ON FUNCTION private.current_user_record_id() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.has_global_role(text[]) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.is_admin() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.has_org_role(uuid,text[]) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.has_outlet_role(uuid,uuid,text[]) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.is_org_member(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_read_org(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_read_outlet(uuid,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_write_outlet(uuid,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.outlet_ids(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.is_sales_or_partner() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.has_valid_subscription(uuid,text,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_access_transaction_scope(uuid,text,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.has_valid_org_app(uuid,text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_write_transaction_scope(uuid,text,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_view_subscription(uuid,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_open_payment_screen(uuid,text,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_view_user(uuid,uuid,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_view_client(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.owns_device(text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_read_payment(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_read_legacy_payment(uuid,uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_read_audit_org(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.user_has_active_app(text) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private.can_read_support_ticket(uuid,uuid,uuid) FROM PUBLIC, anon;

GRANT EXECUTE ON FUNCTION private.current_user_record_id() TO authenticated;
GRANT EXECUTE ON FUNCTION private.has_global_role(text[]) TO authenticated;
GRANT EXECUTE ON FUNCTION private.is_admin() TO authenticated;
GRANT EXECUTE ON FUNCTION private.has_org_role(uuid,text[]) TO authenticated;
GRANT EXECUTE ON FUNCTION private.has_outlet_role(uuid,uuid,text[]) TO authenticated;
GRANT EXECUTE ON FUNCTION private.is_org_member(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_read_org(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_read_outlet(uuid,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_write_outlet(uuid,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.outlet_ids(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.is_sales_or_partner() TO authenticated;
GRANT EXECUTE ON FUNCTION private.has_valid_subscription(uuid,text,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_access_transaction_scope(uuid,text,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.has_valid_org_app(uuid,text) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_write_transaction_scope(uuid,text,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_view_subscription(uuid,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_open_payment_screen(uuid,text,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_view_user(uuid,uuid,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_view_client(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.owns_device(text) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_read_payment(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_read_legacy_payment(uuid,uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_read_audit_org(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION private.user_has_active_app(text) TO authenticated;
GRANT EXECUTE ON FUNCTION private.can_read_support_ticket(uuid,uuid,uuid) TO authenticated;

-- Remove all previous permissive policies for the managed tables before replacing them.
DO $$
DECLARE
  t text;
  p record;
  managed_tables text[] := ARRAY[
    'organizations','profiles','organization_members','app_installations','audit_events',
    'payment_records','plans','subscriptions','localized_content','sync_receipts',
    'outlets','users','roles','user_roles','devices','clients','client_apps','sales_reps',
    'partners','payments','payment_matches','promo_codes','referrals','partner_commissions',
    'notifications','notification_preferences','audit_log','app_versions','parser_rules',
    'support_tickets','backups','client_outlets','payment_claims'
  ];
BEGIN
  FOREACH t IN ARRAY managed_tables LOOP
    FOR p IN
      SELECT polname FROM pg_policy
      WHERE polrelid = format('public.%I', t)::regclass
    LOOP
      EXECUTE format('DROP POLICY %I ON public.%I', p.polname, t);
    END LOOP;
  END LOOP;
END $$;

-- All tables begin with no client grants. Regrant only what a given policy supports.
REVOKE ALL ON TABLE
  public.organizations, public.profiles, public.organization_members, public.app_installations,
  public.audit_events, public.payment_records, public.plans, public.subscriptions,
  public.localized_content, public.sync_receipts,
  public.outlets, public.users, public.roles, public.user_roles, public.devices,
  public.clients, public.client_apps, public.sales_reps, public.partners,
  public.payments, public.payment_matches, public.promo_codes, public.referrals,
  public.partner_commissions, public.notifications, public.notification_preferences,
  public.audit_log, public.app_versions, public.parser_rules, public.support_tickets,
  public.backups, public.client_outlets, public.payment_claims
FROM anon, authenticated;

ALTER TABLE public.organizations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.organization_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_installations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payment_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.plans ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.localized_content ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sync_receipts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.outlets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.clients ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.client_apps ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.sales_reps ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.partners ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payment_matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.promo_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.referrals ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.partner_commissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.parser_rules ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.support_tickets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.backups ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.client_outlets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.payment_claims ENABLE ROW LEVEL SECURITY;

-- Grant only the operations for which a row policy exists.
GRANT SELECT ON public.organizations, public.profiles, public.organization_members,
  public.app_installations, public.audit_events, public.payment_records,
  public.plans, public.subscriptions, public.localized_content,
  public.outlets, public.users, public.roles, public.user_roles, public.devices,
  public.clients, public.client_apps, public.sales_reps, public.partners,
  public.payments, public.promo_codes, public.notifications,
  public.notification_preferences, public.audit_log, public.app_versions,
  public.parser_rules, public.support_tickets, public.client_outlets
TO authenticated;
GRANT UPDATE (display_name, preferred_locale) ON public.profiles TO authenticated;
GRANT UPDATE (read_at, action_done_at) ON public.notifications TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.notification_preferences TO authenticated;
GRANT INSERT ON public.support_tickets TO authenticated;
GRANT INSERT, DELETE ON public.client_outlets TO authenticated;
GRANT SELECT ON public.plans, public.localized_content TO anon;

-- Organization directory: members see only their tenant; no global admin data dump.
CREATE POLICY organizations_select_member
  ON public.organizations FOR SELECT TO authenticated
  USING ((SELECT private.can_read_org(id)));

CREATE POLICY organization_members_select_self_or_parent
  ON public.organization_members FOR SELECT TO authenticated
  USING (
    user_id = (SELECT auth.uid())
    OR (
      (SELECT private.has_valid_org_app(organization_id, NULL::text))
      AND (SELECT private.has_org_role(
        organization_id, ARRAY['owner','mother_account','org_admin']::text[]
      ))
    )
  );

CREATE POLICY app_installations_select_active_or_payment_scope
  ON public.app_installations FOR SELECT TO authenticated
  USING (
    (SELECT private.can_read_org(organization_id))
    AND (
      (SELECT private.user_has_active_app(app_code))
      OR (SELECT private.can_open_payment_screen(organization_id, app_code, NULL::uuid))
    )
  );

CREATE POLICY profiles_select_self
  ON public.profiles FOR SELECT TO authenticated
  USING (id = (SELECT auth.uid()));
CREATE POLICY profiles_update_self
  ON public.profiles FOR UPDATE TO authenticated
  USING (id = (SELECT auth.uid()))
  WITH CHECK (id = (SELECT auth.uid()));

CREATE POLICY outlets_select_assigned_scope
  ON public.outlets FOR SELECT TO authenticated
  USING (
    (SELECT private.can_read_outlet(organization_id, id))
    AND (
      (SELECT private.has_valid_org_app(organization_id, NULL::text))
      OR EXISTS (
        SELECT 1
        FROM public.subscriptions AS s
        WHERE s.organization_id = outlets.organization_id
          AND s.outlet_id = outlets.id
          AND (SELECT private.can_open_payment_screen(
            s.organization_id, s.app::text, s.outlet_id
          ))
      )
    )
  );

CREATE POLICY users_select_self_or_visible_team
  ON public.users FOR SELECT TO authenticated
  USING (
    id = (SELECT private.current_user_record_id())
    OR EXISTS (
      SELECT 1 FROM public.user_roles AS ur
      WHERE ur.user_id = users.id
        AND ur.revoked_at IS NULL
        AND (SELECT private.has_valid_org_app(ur.organization_id, NULL::text))
        AND (SELECT private.can_view_user(ur.user_id, ur.organization_id, ur.outlet_id))
    )
  );

CREATE POLICY roles_select_authenticated
  ON public.roles FOR SELECT TO authenticated
  USING (true);

CREATE POLICY user_roles_select_self_or_visible_team
  ON public.user_roles FOR SELECT TO authenticated
  USING (
    user_id = (SELECT private.current_user_record_id())
    OR (
      (SELECT private.has_valid_org_app(organization_id, NULL::text))
      AND (SELECT private.can_view_user(user_id, organization_id, outlet_id))
    )
  );

CREATE POLICY devices_select_own
  ON public.devices FOR SELECT TO authenticated
  USING (user_id = (SELECT private.current_user_record_id()));

CREATE POLICY clients_select_assigned_scope
  ON public.clients FOR SELECT TO authenticated
  USING ((SELECT private.can_view_client(id)));

CREATE POLICY client_outlets_select_assigned_scope
  ON public.client_outlets FOR SELECT TO authenticated
  USING (
    (SELECT private.can_read_outlet(organization_id, outlet_id))
    AND (SELECT private.has_valid_org_app(organization_id, NULL::text))
  );
CREATE POLICY client_outlets_insert_parent_only
  ON public.client_outlets FOR INSERT TO authenticated
  WITH CHECK (
    (SELECT private.has_valid_org_app(organization_id, NULL::text))
    AND (SELECT private.has_org_role(
      organization_id, ARRAY['owner','mother_account','org_admin']::text[]
    ))
    AND assigned_by = (SELECT private.current_user_record_id())
  );
CREATE POLICY client_outlets_delete_parent_only
  ON public.client_outlets FOR DELETE TO authenticated
  USING (
    (SELECT private.has_valid_org_app(organization_id, NULL::text))
    AND (SELECT private.has_org_role(
      organization_id, ARRAY['owner','mother_account','org_admin']::text[]
    ))
  );

CREATE POLICY client_apps_select_visible_client
  ON public.client_apps FOR SELECT TO authenticated
  USING ((SELECT private.can_view_client(client_id)));

CREATE POLICY sales_reps_select_self
  ON public.sales_reps FOR SELECT TO authenticated
  USING (user_id = (SELECT private.current_user_record_id()));

CREATE POLICY partners_select_parent_org
  ON public.partners FOR SELECT TO authenticated
  USING (
    organization_id IS NOT NULL
    AND (SELECT private.has_valid_org_app(organization_id, NULL::text))
    AND (SELECT private.has_org_role(
      organization_id, ARRAY['owner','mother_account','org_admin']::text[]
    ))
  );

-- Plans are non-personal catalogue data; subscription rows stay visible to
-- their owner/mother account and to the platform admin for subscription support.
CREATE POLICY plans_select_active
  ON public.plans FOR SELECT TO anon, authenticated
  USING (active AND deleted_at IS NULL);

CREATE POLICY subscriptions_select_scope_or_platform_admin
  ON public.subscriptions FOR SELECT TO authenticated
  USING ((SELECT private.can_view_subscription(organization_id, outlet_id)));

-- No platform admin, commercial or partner can fetch payment detail. A business
-- user sees only payment rows for an outlet with a subscription still in grace.
CREATE POLICY payments_select_active_transaction_scope
  ON public.payments FOR SELECT TO authenticated
  USING ((SELECT private.can_read_payment(id)));

CREATE POLICY payment_records_select_active_transaction_scope
  ON public.payment_records FOR SELECT TO authenticated
  USING ((SELECT private.can_read_legacy_payment(organization_id, subscription_id)));

CREATE POLICY promo_codes_select_active_app_users
  ON public.promo_codes FOR SELECT TO authenticated
  USING (
    active
    AND deleted_at IS NULL
    AND (app IS NULL OR (SELECT private.user_has_active_app(app::text)))
    AND (app IS NOT NULL OR (SELECT private.user_has_active_app(NULL::text)))
  );

CREATE POLICY notifications_select_recipient_active_app
  ON public.notifications FOR SELECT TO authenticated
  USING (
    recipient_user_id = (SELECT private.current_user_record_id())
    AND deleted_at IS NULL
    AND (app IS NULL OR (SELECT private.user_has_active_app(app::text)))
  );

CREATE POLICY notifications_update_recipient
  ON public.notifications FOR UPDATE TO authenticated
  USING (
    recipient_user_id = (SELECT private.current_user_record_id())
    AND deleted_at IS NULL
    AND (app IS NULL OR (SELECT private.user_has_active_app(app::text)))
  )
  WITH CHECK (
    recipient_user_id = (SELECT private.current_user_record_id())
    AND deleted_at IS NULL
    AND (app IS NULL OR (SELECT private.user_has_active_app(app::text)))
  );

CREATE POLICY notification_preferences_select_own
  ON public.notification_preferences FOR SELECT TO authenticated
  USING (user_id = (SELECT private.current_user_record_id()));
CREATE POLICY notification_preferences_insert_own
  ON public.notification_preferences FOR INSERT TO authenticated
  WITH CHECK (user_id = (SELECT private.current_user_record_id()));
CREATE POLICY notification_preferences_update_own
  ON public.notification_preferences FOR UPDATE TO authenticated
  USING (user_id = (SELECT private.current_user_record_id()))
  WITH CHECK (user_id = (SELECT private.current_user_record_id()));
CREATE POLICY notification_preferences_delete_own
  ON public.notification_preferences FOR DELETE TO authenticated
  USING (user_id = (SELECT private.current_user_record_id()));

CREATE POLICY audit_events_select_parent_only
  ON public.audit_events FOR SELECT TO authenticated
  USING (
    (SELECT private.has_valid_org_app(organization_id, NULL::text))
    AND (SELECT private.can_read_audit_org(organization_id))
  );
CREATE POLICY audit_log_select_parent_only
  ON public.audit_log FOR SELECT TO authenticated
  USING (
    organization_id IS NOT NULL
    AND (SELECT private.has_valid_org_app(organization_id, NULL::text))
    AND (SELECT private.can_read_audit_org(organization_id))
  );

CREATE POLICY localized_content_read_all
  ON public.localized_content FOR SELECT TO anon, authenticated
  USING (true);

CREATE POLICY app_versions_select_active_app
  ON public.app_versions FOR SELECT TO authenticated
  USING (
    deleted_at IS NULL
    AND (SELECT private.user_has_active_app(app::text))
  );

CREATE POLICY parser_rules_select_active_subscribers
  ON public.parser_rules FOR SELECT TO authenticated
  USING (
    enabled
    AND deleted_at IS NULL
    AND (effective_until IS NULL OR effective_until > now())
    AND (app IS NULL OR (SELECT private.user_has_active_app(app::text)))
    AND (app IS NOT NULL OR (SELECT private.user_has_active_app(NULL::text)))
  );

CREATE POLICY support_tickets_select_participants
  ON public.support_tickets FOR SELECT TO authenticated
  USING (
    deleted_at IS NULL
    AND (app IS NULL OR (SELECT private.user_has_active_app(app::text)))
    AND (SELECT private.can_read_support_ticket(created_by, assigned_to, client_id))
  );
CREATE POLICY support_tickets_insert_self
  ON public.support_tickets FOR INSERT TO authenticated
  WITH CHECK (
    created_by = (SELECT private.current_user_record_id())
    AND (
      client_id IS NULL
      OR (SELECT private.can_view_client(client_id))
    )
  );

-- No client policies or grants are created for payment_matches, referrals,
-- partner_commissions, backups, sync_receipts or payment_claims. They remain
-- service-role only; payment_claims is written only through the narrow RPC.

-- The payment-screen recovery endpoint records only the fact that the user
-- pressed "J'ai payé". It cannot confirm or alter a payment or subscription.
-- Privileged payment acknowledgement stays in the non-exposed private schema.
CREATE OR REPLACE FUNCTION private.acknowledge_payment(p_subscription_id uuid)
RETURNS uuid
LANGUAGE plpgsql
VOLATILE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_subscription public.subscriptions%ROWTYPE;
  v_user_id uuid;
  v_claim_id uuid;
BEGIN
  IF (SELECT auth.uid()) IS NULL THEN
    RAISE EXCEPTION 'Authentication required' USING ERRCODE = '42501';
  END IF;

  v_user_id := (SELECT private.current_user_record_id());
  IF v_user_id IS NULL THEN
    RAISE EXCEPTION 'Application user is not provisioned' USING ERRCODE = '42501';
  END IF;

  SELECT s.* INTO v_subscription
  FROM public.subscriptions AS s
  WHERE s.id = p_subscription_id
    AND s.deleted_at IS NULL;

  IF NOT FOUND OR v_subscription.app IS NULL THEN
    RAISE EXCEPTION 'Subscription not found' USING ERRCODE = 'P0002';
  END IF;

  IF NOT (SELECT private.can_open_payment_screen(
    v_subscription.organization_id, v_subscription.app::text, v_subscription.outlet_id
  )) THEN
    RAISE EXCEPTION 'Payment screen access denied' USING ERRCODE = '42501';
  END IF;

  IF v_subscription.status IN ('cancelled','suspended') THEN
    RAISE EXCEPTION 'This subscription cannot accept a payment acknowledgement' USING ERRCODE = '22023';
  END IF;

  INSERT INTO public.payment_claims (
    subscription_id, organization_id, client_id, outlet_id, app, claimant_user_id
  )
  VALUES (
    v_subscription.id, v_subscription.organization_id, v_subscription.client_id,
    v_subscription.outlet_id, v_subscription.app, v_user_id
  )
  ON CONFLICT (subscription_id) WHERE status = 'submitted'
  DO UPDATE SET last_submitted_at = now()
  RETURNING id INTO v_claim_id;

  UPDATE public.subscriptions
  SET payment_acknowledged_at = now(),
      payment_acknowledged_by = v_user_id
  WHERE id = v_subscription.id;

  INSERT INTO public.audit_log (
    actor_user_id, organization_id, action, entity_table, entity_id, metadata
  )
  VALUES (
    v_user_id, v_subscription.organization_id, 'payment.acknowledged',
    'subscriptions', v_subscription.id::text,
    jsonb_build_object('claim_id', v_claim_id, 'app_code', v_subscription.app::text)
  );

  RETURN v_claim_id;
END;
$$;

REVOKE ALL ON FUNCTION private.acknowledge_payment(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.acknowledge_payment(uuid) TO authenticated;

-- Public RPC surface is SECURITY INVOKER only; authorization remains inside
-- the private SECURITY DEFINER implementation.
CREATE OR REPLACE FUNCTION public.acknowledge_payment(p_subscription_id uuid)
RETURNS uuid
LANGUAGE sql
VOLATILE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT private.acknowledge_payment(p_subscription_id);
$$;
REVOKE ALL ON FUNCTION public.acknowledge_payment(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.acknowledge_payment(uuid) TO authenticated;

-- The platform administrator receives only subscription/payment aggregates,
-- never organization/client identifiers or individual payment rows.
CREATE OR REPLACE FUNCTION private.admin_subscription_summary()
RETURNS TABLE (
  app_code text,
  subscription_status text,
  subscription_count bigint,
  matched_payment_count bigint,
  matched_amount_xaf bigint
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF NOT (SELECT private.is_admin()) THEN
    RAISE EXCEPTION 'Platform administrator role required' USING ERRCODE = '42501';
  END IF;

  RETURN QUERY
  WITH payment_totals AS (
    SELECT
      p.subscription_id,
      count(*) FILTER (WHERE p.status = 'matched')::bigint AS matched_count,
      COALESCE(sum(p.amount_xaf) FILTER (WHERE p.status = 'matched'), 0)::bigint AS matched_amount
    FROM public.payments AS p
    WHERE p.deleted_at IS NULL
    GROUP BY p.subscription_id
  )
  SELECT
    COALESCE(s.app::text, 'unassigned') AS app_code,
    s.status AS subscription_status,
    count(*)::bigint AS subscription_count,
    COALESCE(sum(pt.matched_count), 0)::bigint AS matched_payment_count,
    COALESCE(sum(pt.matched_amount), 0)::bigint AS matched_amount_xaf
  FROM public.subscriptions AS s
  LEFT JOIN payment_totals AS pt ON pt.subscription_id = s.id
  WHERE s.deleted_at IS NULL
  GROUP BY COALESCE(s.app::text, 'unassigned'), s.status
  ORDER BY app_code, subscription_status;
END;
$$;

REVOKE ALL ON FUNCTION private.admin_subscription_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.admin_subscription_summary() TO authenticated;

CREATE OR REPLACE FUNCTION public.admin_subscription_summary()
RETURNS TABLE (
  app_code text,
  subscription_status text,
  subscription_count bigint,
  matched_payment_count bigint,
  matched_amount_xaf bigint
)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT * FROM private.admin_subscription_summary();
$$;
REVOKE ALL ON FUNCTION public.admin_subscription_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.admin_subscription_summary() TO authenticated;

COMMENT ON FUNCTION private.can_access_transaction_scope(uuid,text,uuid) IS
  'RLS helper for future business transaction tables: exact outlet scope + a valid app subscription; platform admin, sales_rep and partner roles never pass.';
COMMENT ON FUNCTION private.can_write_transaction_scope(uuid,text,uuid) IS
  'RLS helper for future transaction writes: exact outlet scope, write-capable role and unexpired subscription within configured grace_days.';
COMMENT ON FUNCTION public.acknowledge_payment(uuid) IS
  'Payment-screen-only acknowledgement ("J''ai payé"); creates/reuses a claim and never validates a payment.';
COMMENT ON FUNCTION public.admin_subscription_summary() IS
  'Aggregated platform metrics only; intentionally excludes client, organization and payment-row identifiers.';

COMMIT;
