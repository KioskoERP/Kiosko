-- Contract for the post-login outlet-selection flow.
-- Run after migrations 0.2–0.4 and the Kiosko login/outlet-selection migration.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(9);

SELECT extensions.ok(
  to_regprocedure('private.current_user_app_outlets(text)') IS NOT NULL,
  'private current-user outlet resolver exists'
);
SELECT extensions.ok(
  to_regprocedure('public.list_my_app_outlets(text)') IS NOT NULL,
  'public RPC for listing authorized outlets exists'
);
SELECT extensions.ok(
  (SELECT prosecdef FROM pg_proc WHERE oid='private.current_user_app_outlets(text)'::regprocedure),
  'private resolver is SECURITY DEFINER'
);
SELECT extensions.ok(
  NOT (SELECT prosecdef FROM pg_proc WHERE oid='public.list_my_app_outlets(text)'::regprocedure),
  'public RPC remains SECURITY INVOKER'
);
SELECT extensions.ok(
  has_function_privilege('authenticated','public.list_my_app_outlets(text)','EXECUTE'),
  'authenticated users can call the outlet-list RPC'
);
SELECT extensions.ok(
  NOT has_function_privilege('anon','public.list_my_app_outlets(text)','EXECUTE'),
  'anonymous users cannot call the outlet-list RPC'
);
SELECT extensions.ok(
  has_function_privilege('authenticated','private.current_user_app_outlets(text)','EXECUTE'),
  'authenticated role can execute the private resolver through its wrapper'
);
SELECT extensions.ok(
  NOT has_function_privilege('anon','private.current_user_app_outlets(text)','EXECUTE'),
  'anonymous role cannot execute the private resolver'
);
SELECT extensions.ok(
  (
    SELECT pg_get_functiondef('private.current_user_app_outlets(text)'::regprocedure)
      LIKE '%auth.uid()%'
      AND pg_get_functiondef('private.current_user_app_outlets(text)'::regprocedure)
        LIKE '%account_security%'
      AND pg_get_functiondef('private.current_user_app_outlets(text)'::regprocedure)
        LIKE '%subscription_access_allowed%'
      AND pg_get_functiondef('private.current_user_app_outlets(text)'::regprocedure)
        LIKE '%user_roles%'
  ),
  'resolver binds identity, password-change gate, role scope and subscription access'
);

SELECT * FROM extensions.finish();
