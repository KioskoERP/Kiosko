-- Kiosko: separate authentication from outlet selection.
-- The authenticated user may discover only active outlets for which they have
-- an active role and an accessible subscription for the requested application.
BEGIN;

GRANT USAGE ON SCHEMA private TO authenticated;

CREATE OR REPLACE FUNCTION private.current_user_app_outlets(p_app_code text)
RETURNS TABLE (
  organization_id uuid,
  organization_name text,
  outlet_id uuid,
  outlet_code text,
  outlet_name text,
  role_code text,
  subscription_id uuid,
  tier_code text,
  subscription_status text,
  expires_at timestamptz,
  grace_days integer
)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT DISTINCT ON (o.id)
    o.organization_id,
    org.name,
    o.id,
    o.code,
    o.name,
    r.code,
    s.id,
    s.tier_code,
    s.status::text,
    s.expires_at,
    s.grace_days
  FROM public.users u
  JOIN public.user_roles ur
    ON ur.user_id = u.id
   AND ur.revoked_at IS NULL
   AND ur.organization_id IS NOT NULL
  JOIN public.roles r
    ON r.id = ur.role_id
   AND r.deleted_at IS NULL
  JOIN public.organizations org
    ON org.id = ur.organization_id
   AND org.status = 'active'
   AND org.deleted_at IS NULL
  JOIN public.outlets o
    ON o.organization_id = ur.organization_id
   AND (ur.outlet_id IS NULL OR ur.outlet_id = o.id)
   AND o.status = 'active'
   AND o.deleted_at IS NULL
  JOIN public.subscriptions s
    ON s.organization_id = o.organization_id
   AND s.outlet_id = o.id
   AND s.app::text = p_app_code
   AND s.deleted_at IS NULL
   AND private.subscription_access_allowed(s.id, now())
  WHERE u.auth_user_id = (SELECT auth.uid())
    AND u.status = 'active'
    AND u.deleted_at IS NULL
    AND p_app_code IN ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel')
    AND NOT EXISTS (
      SELECT 1
      FROM public.account_security security
      WHERE security.user_id = u.id
        AND security.must_change_password = true
    )
    AND r.code IN ('owner','mother_account','org_admin','manager','operator','viewer')
  ORDER BY
    o.id,
    CASE WHEN ur.outlet_id = o.id THEN 0 ELSE 1 END,
    s.expires_at DESC,
    ur.granted_at DESC,
    r.code;
$$;

REVOKE ALL ON FUNCTION private.current_user_app_outlets(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.current_user_app_outlets(text) TO authenticated;

CREATE OR REPLACE FUNCTION public.list_my_app_outlets(p_app_code text)
RETURNS TABLE (
  organization_id uuid,
  organization_name text,
  outlet_id uuid,
  outlet_code text,
  outlet_name text,
  role_code text,
  subscription_id uuid,
  tier_code text,
  subscription_status text,
  expires_at timestamptz,
  grace_days integer
)
LANGUAGE sql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
  SELECT *
  FROM private.current_user_app_outlets(p_app_code);
$$;

REVOKE ALL ON FUNCTION public.list_my_app_outlets(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.list_my_app_outlets(text) TO authenticated;

COMMIT;
