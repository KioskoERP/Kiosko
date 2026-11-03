-- Prompt 0.3 — Local PostgreSQL/Supabase RLS scenario tests.
-- Run ONLY on a disposable local Supabase database after migrations 0.2 and 0.3.
-- The pgTAP runner wraps this file in a transaction and rolls back all fixtures.
-- The script switches to authenticated with test JWT claims and asserts isolation.
-- Never run against production.
--
-- Expected:
-- 1. Mother account sees both outlets and all rows of its organization only.
-- 2. Outlet manager sees only its assigned outlet and cannot see the owner user.
-- 3. Organization B cannot see Organization A; no cross-tenant rows.
-- 4. Platform admin can read subscriptions and aggregate totals, but sees zero
--    transaction rows and zero payment-detail rows.
-- 5. Sales representative and partner see zero transaction/payment rows even
--    when an outlet role is also assigned.
-- 6. Subscription 2 days past expiry with 7 grace days still works.
-- 7. Subscription 10 days past expiry with 3 grace days cannot read/write app
--    transactions, but can read its own subscription and submit "J'ai payé".
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;

-- The Supabase pgTAP runner executes statements in autocommit mode. Keep fixture
-- rows, JWT claims and SET LOCAL ROLE changes in an explicit transaction.
BEGIN;
SELECT extensions.plan(11);

-- Stable test identities. auth.users fixture rows do not represent real logins.
INSERT INTO auth.users (
  id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at
) VALUES
  ('10000000-0000-4000-8000-000000000001','authenticated','authenticated','rls-owner-a@local.test','test-only',now(),'{}','{"role":"platform_admin"}',now(),now()),
  ('10000000-0000-4000-8000-000000000002','authenticated','authenticated','rls-manager-a1@local.test','test-only',now(),'{}','{}',now(),now()),
  ('10000000-0000-4000-8000-000000000003','authenticated','authenticated','rls-owner-b@local.test','test-only',now(),'{}','{}',now(),now()),
  ('10000000-0000-4000-8000-000000000004','authenticated','authenticated','rls-platform-admin@local.test','test-only',now(),'{}','{}',now(),now()),
  ('10000000-0000-4000-8000-000000000005','authenticated','authenticated','rls-sales-rep@local.test','test-only',now(),'{}','{}',now(),now()),
  ('10000000-0000-4000-8000-000000000006','authenticated','authenticated','rls-partner@local.test','test-only',now(),'{}','{}',now(),now()),
  ('10000000-0000-4000-8000-000000000007','authenticated','authenticated','rls-expired-owner@local.test','test-only',now(),'{}','{}',now(),now()),
  ('10000000-0000-4000-8000-000000000008','authenticated','authenticated','rls-grace-manager@local.test','test-only',now(),'{}','{}',now(),now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.organizations (id,name,slug)
VALUES
 ('20000000-0000-4000-8000-000000000001','RLS Organisation A','rls-org-a'),
 ('20000000-0000-4000-8000-000000000002','RLS Organisation B','rls-org-b'),
 ('20000000-0000-4000-8000-000000000003','RLS Organisation Expired','rls-org-expired'),
 ('20000000-0000-4000-8000-000000000004','RLS Organisation Grace','rls-org-grace')
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.outlets (id,organization_id,code,name)
VALUES
 ('30000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','A-01','A Point 1'),
 ('30000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000001','A-02','A Point 2'),
 ('30000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000002','B-01','B Point 1'),
 ('30000000-0000-4000-8000-000000000004','20000000-0000-4000-8000-000000000003','X-01','Expired Point'),
 ('30000000-0000-4000-8000-000000000005','20000000-0000-4000-8000-000000000004','G-01','Grace Point')
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.users (id,auth_user_id,email,display_name,status)
VALUES
 ('40000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','rls-owner-a@local.test','Owner A','active'),
 ('40000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000002','rls-manager-a1@local.test','Manager A1','active'),
 ('40000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000003','rls-owner-b@local.test','Owner B','active'),
 ('40000000-0000-4000-8000-000000000004','10000000-0000-4000-8000-000000000004','rls-platform-admin@local.test','Platform Admin','active'),
 ('40000000-0000-4000-8000-000000000005','10000000-0000-4000-8000-000000000005','rls-sales-rep@local.test','Sales Rep','active'),
 ('40000000-0000-4000-8000-000000000006','10000000-0000-4000-8000-000000000006','rls-partner@local.test','Partner','active'),
 ('40000000-0000-4000-8000-000000000007','10000000-0000-4000-8000-000000000007','rls-expired-owner@local.test','Expired Owner','active'),
 ('40000000-0000-4000-8000-000000000008','10000000-0000-4000-8000-000000000008','rls-grace-manager@local.test','Grace Manager','active')
ON CONFLICT (id) DO NOTHING;

-- Prompt 0.4 requires a completed password change and an active device bound
-- to the exact JWT session. These fixtures model fully provisioned accounts.
INSERT INTO public.account_security (user_id,must_change_password,password_changed_at)
VALUES
 ('40000000-0000-4000-8000-000000000001',false,now()),
 ('40000000-0000-4000-8000-000000000002',false,now()),
 ('40000000-0000-4000-8000-000000000003',false,now()),
 ('40000000-0000-4000-8000-000000000004',false,now()),
 ('40000000-0000-4000-8000-000000000005',false,now()),
 ('40000000-0000-4000-8000-000000000006',false,now()),
 ('40000000-0000-4000-8000-000000000007',false,now()),
 ('40000000-0000-4000-8000-000000000008',false,now());

INSERT INTO public.devices (
  user_id,device_id,app,app_version_code,organization_id,outlet_id,auth_session_id,last_seen_at
) VALUES
 ('40000000-0000-4000-8000-000000000001','rls-device-01','kiosko',1,'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','a0000000-0000-4000-8000-000000000001',now()),
 ('40000000-0000-4000-8000-000000000002','rls-device-02','kiosko',1,'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','a0000000-0000-4000-8000-000000000002',now()),
 ('40000000-0000-4000-8000-000000000003','rls-device-03','kiosko',1,'20000000-0000-4000-8000-000000000002','30000000-0000-4000-8000-000000000003','a0000000-0000-4000-8000-000000000003',now()),
 ('40000000-0000-4000-8000-000000000004','rls-device-04','kiosko',1,NULL,NULL,'a0000000-0000-4000-8000-000000000004',now()),
 ('40000000-0000-4000-8000-000000000005','rls-device-05','kiosko',1,'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','a0000000-0000-4000-8000-000000000005',now()),
 ('40000000-0000-4000-8000-000000000006','rls-device-06','kiosko',1,'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','a0000000-0000-4000-8000-000000000006',now()),
 ('40000000-0000-4000-8000-000000000007','rls-device-07','kiosko',1,'20000000-0000-4000-8000-000000000003','30000000-0000-4000-8000-000000000004','a0000000-0000-4000-8000-000000000007',now()),
 ('40000000-0000-4000-8000-000000000008','rls-device-08','kiosko',1,'20000000-0000-4000-8000-000000000004','30000000-0000-4000-8000-000000000005','a0000000-0000-4000-8000-000000000008',now());

INSERT INTO public.user_roles (user_id,role_id,organization_id,outlet_id)
VALUES
 ('40000000-0000-4000-8000-000000000001',(SELECT id FROM public.roles WHERE code='mother_account'),'20000000-0000-4000-8000-000000000001',NULL),
 ('40000000-0000-4000-8000-000000000002',(SELECT id FROM public.roles WHERE code='manager'),'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001'),
 ('40000000-0000-4000-8000-000000000003',(SELECT id FROM public.roles WHERE code='owner'),'20000000-0000-4000-8000-000000000002',NULL),
 ('40000000-0000-4000-8000-000000000004',(SELECT id FROM public.roles WHERE code='platform_admin'),NULL,NULL),
 ('40000000-0000-4000-8000-000000000005',(SELECT id FROM public.roles WHERE code='sales_rep'),NULL,NULL),
 ('40000000-0000-4000-8000-000000000005',(SELECT id FROM public.roles WHERE code='manager'),'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001'),
 ('40000000-0000-4000-8000-000000000006',(SELECT id FROM public.roles WHERE code='partner'),NULL,NULL),
 ('40000000-0000-4000-8000-000000000006',(SELECT id FROM public.roles WHERE code='manager'),'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001'),
 ('40000000-0000-4000-8000-000000000007',(SELECT id FROM public.roles WHERE code='owner'),'20000000-0000-4000-8000-000000000003',NULL),
 ('40000000-0000-4000-8000-000000000008',(SELECT id FROM public.roles WHERE code='manager'),'20000000-0000-4000-8000-000000000004','30000000-0000-4000-8000-000000000005');

INSERT INTO public.clients (id,organization_id,client_code,display_name,created_by,status)
VALUES
 ('50000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','RLS-CLIENT-A','Client A','40000000-0000-4000-8000-000000000001','active'),
 ('50000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000002','RLS-CLIENT-B','Client B','40000000-0000-4000-8000-000000000003','active'),
 ('50000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000003','RLS-CLIENT-X','Client X','40000000-0000-4000-8000-000000000007','active'),
 ('50000000-0000-4000-8000-000000000004','20000000-0000-4000-8000-000000000004','RLS-CLIENT-G','Client G','40000000-0000-4000-8000-000000000008','active')
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.client_apps (client_id,app,enabled,configured_by)
VALUES
 ('50000000-0000-4000-8000-000000000001','kiosko',true,'40000000-0000-4000-8000-000000000001'),
 ('50000000-0000-4000-8000-000000000002','kiosko',true,'40000000-0000-4000-8000-000000000003'),
 ('50000000-0000-4000-8000-000000000003','kiosko',true,'40000000-0000-4000-8000-000000000007'),
 ('50000000-0000-4000-8000-000000000004','kiosko',true,'40000000-0000-4000-8000-000000000008')
ON CONFLICT (client_id,app) DO NOTHING;

INSERT INTO public.plans (
  id,code,name,price_minor,price_xaf,currency,interval_unit,active,app,tier_code,duration_days,grace_days
) VALUES (
  '60000000-0000-4000-8000-000000000001','rls-kiosko','RLS Kiosko',1000,1000,'XAF','month',true,'kiosko','test',30,0
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.subscriptions (
  id,organization_id,client_id,plan_id,app,tier_code,status,starts_at,ends_at,expires_at,outlet_id,grace_days
) VALUES
 ('70000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001','60000000-0000-4000-8000-000000000001','kiosko','test','active',now()-interval '1 day',now()+interval '10 days',now()+interval '10 days','30000000-0000-4000-8000-000000000001',0),
 ('70000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001','60000000-0000-4000-8000-000000000001','kiosko','test','active',now()-interval '1 day',now()+interval '10 days',now()+interval '10 days','30000000-0000-4000-8000-000000000002',0),
 ('70000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000002','50000000-0000-4000-8000-000000000002','60000000-0000-4000-8000-000000000001','kiosko','test','active',now()-interval '1 day',now()+interval '10 days',now()+interval '10 days','30000000-0000-4000-8000-000000000003',0),
 ('70000000-0000-4000-8000-000000000004','20000000-0000-4000-8000-000000000003','50000000-0000-4000-8000-000000000003','60000000-0000-4000-8000-000000000001','kiosko','test','past_due',now()-interval '60 days',now()-interval '10 days',now()-interval '10 days','30000000-0000-4000-8000-000000000004',3),
 ('70000000-0000-4000-8000-000000000005','20000000-0000-4000-8000-000000000004','50000000-0000-4000-8000-000000000004','60000000-0000-4000-8000-000000000001','kiosko','test','past_due',now()-interval '60 days',now()-interval '2 days',now()-interval '2 days','30000000-0000-4000-8000-000000000005',7)
ON CONFLICT (id) DO NOTHING;

INSERT INTO public.payments (
  id,client_id,subscription_id,amount_xaf,currency,provider,provider_transaction_id,status,paid_at
) VALUES (
  '80000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001',
  '70000000-0000-4000-8000-000000000001',1000,'XAF','test_provider','RLS-TX-001','matched',now()
)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE public.rls_prompt03_test_transactions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid NOT NULL,
  outlet_id uuid NOT NULL,
  app_code text NOT NULL,
  description text NOT NULL,
  amount_xaf bigint NOT NULL
);
ALTER TABLE public.rls_prompt03_test_transactions ENABLE ROW LEVEL SECURITY;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.rls_prompt03_test_transactions TO authenticated;
CREATE POLICY rls_prompt03_test_transaction_scope
  ON public.rls_prompt03_test_transactions FOR ALL TO authenticated
  USING ((SELECT private.can_access_transaction_scope(organization_id,app_code,outlet_id)))
  WITH CHECK ((SELECT private.can_write_transaction_scope(organization_id,app_code,outlet_id)));

INSERT INTO public.rls_prompt03_test_transactions (id,organization_id,outlet_id,app_code,description,amount_xaf)
VALUES
 ('90000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','kiosko','A outlet 1 transaction',100),
 ('90000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000002','kiosko','A outlet 2 owner-only transaction',200),
 ('90000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000002','30000000-0000-4000-8000-000000000003','kiosko','B transaction',300),
 ('90000000-0000-4000-8000-000000000004','20000000-0000-4000-8000-000000000003','30000000-0000-4000-8000-000000000004','kiosko','Expired subscription transaction',400),
 ('90000000-0000-4000-8000-000000000005','20000000-0000-4000-8000-000000000004','30000000-0000-4000-8000-000000000005','kiosko','Within grace transaction',500);

-- Scenario 1: parent/mother account sees all outlets and rows of its own tenant only.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000001","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000001"}',true);

-- Assert each authorization layer independently so failures identify the
-- exact boundary instead of collapsing into a generic zero-row RLS failure.
SELECT extensions.ok(
  auth.uid() = '10000000-0000-4000-8000-000000000001'::uuid,
  'JWT subject is available after switching to authenticated'
);
SELECT extensions.ok(
  private.current_user_record_id() = '40000000-0000-4000-8000-000000000001'::uuid,
  'JWT subject resolves to the active application user'
);
SELECT extensions.ok(
  private.has_org_role(
    '20000000-0000-4000-8000-000000000001',
    ARRAY['owner','mother_account','org_admin']::text[]
  ),
  'Mother account has its organization-level role'
);
SELECT extensions.ok(
  private.has_valid_subscription(
    '20000000-0000-4000-8000-000000000001','kiosko',
    '30000000-0000-4000-8000-000000000001'
  ),
  'Mother account first outlet has a valid subscription'
);
SELECT extensions.ok(
  private.can_read_outlet(
    '20000000-0000-4000-8000-000000000001',
    '30000000-0000-4000-8000-000000000001'
  ),
  'Mother account can read its first outlet'
);
SELECT extensions.ok(
  private.can_read_outlet(
    '20000000-0000-4000-8000-000000000001',
    '30000000-0000-4000-8000-000000000002'
  ),
  'Mother account can read its second outlet'
);
SELECT extensions.ok(
  private.can_access_transaction_scope(
    '20000000-0000-4000-8000-000000000001','kiosko',
    '30000000-0000-4000-8000-000000000001'
  ),
  'Mother account can access its first outlet transaction scope'
);
SELECT extensions.ok(
  private.can_access_transaction_scope(
    '20000000-0000-4000-8000-000000000001','kiosko',
    '30000000-0000-4000-8000-000000000002'
  ),
  'Mother account can access its second outlet transaction scope'
);
SELECT extensions.ok(
  (SELECT count(*) FROM public.rls_prompt03_test_transactions) = 2,
  'Mother account sees exactly its two transaction rows'
);
SELECT extensions.ok(
  cardinality(private.outlet_ids('20000000-0000-4000-8000-000000000001')) = 2,
  'Mother account resolves exactly two authorized outlets'
);

DO $$
DECLARE n integer; outlet_count integer;
BEGIN
  IF current_user <> 'authenticated' THEN
    RAISE EXCEPTION 'FAIL RLS test context: expected current_user authenticated, got % (session_user=%)',
      current_user, session_user;
  END IF;
  IF EXISTS (
    SELECT 1 FROM pg_roles
    WHERE rolname = current_user AND (rolsuper OR rolbypassrls)
  ) THEN
    RAISE EXCEPTION 'FAIL RLS test context: role % can bypass row security', current_user;
  END IF;
  IF private.is_admin() THEN RAISE EXCEPTION 'FAIL user-editable metadata escalated the mother account to platform admin'; END IF;
  RAISE NOTICE 'RLS helper decisions for mother account: own outlet 1=%, own outlet 2=%, tenant B=%, expired tenant=%, grace tenant=%',
    private.can_access_transaction_scope('20000000-0000-4000-8000-000000000001','kiosko','30000000-0000-4000-8000-000000000001'),
    private.can_access_transaction_scope('20000000-0000-4000-8000-000000000001','kiosko','30000000-0000-4000-8000-000000000002'),
    private.can_access_transaction_scope('20000000-0000-4000-8000-000000000002','kiosko','30000000-0000-4000-8000-000000000003'),
    private.can_access_transaction_scope('20000000-0000-4000-8000-000000000003','kiosko','30000000-0000-4000-8000-000000000004'),
    private.can_access_transaction_scope('20000000-0000-4000-8000-000000000004','kiosko','30000000-0000-4000-8000-000000000005');
  SELECT count(*) INTO n FROM public.rls_prompt03_test_transactions;
  IF n <> 2 THEN RAISE EXCEPTION 'FAIL mother account row count: expected 2, got %', n; END IF;
  SELECT cardinality(private.outlet_ids('20000000-0000-4000-8000-000000000001')) INTO outlet_count;
  IF outlet_count <> 2 THEN RAISE EXCEPTION 'FAIL mother account outlet_ids: expected 2, got %', outlet_count; END IF;
  RAISE NOTICE 'PASS 1 — mother account sees both own outlets, no other tenant, and cannot self-assign platform admin via profile metadata';
END $$;
RESET ROLE;

-- Scenario 2: manager sees only its explicitly assigned outlet.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000002',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000002","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000002"}',true);

DO $$
DECLARE n integer; owner_count integer;
BEGIN
  SELECT count(*) INTO n FROM public.rls_prompt03_test_transactions;
  IF n <> 1 THEN RAISE EXCEPTION 'FAIL manager row count: expected 1, got %', n; END IF;
  SELECT count(*) INTO owner_count FROM public.users
    WHERE auth_user_id='10000000-0000-4000-8000-000000000001';
  IF owner_count <> 0 THEN RAISE EXCEPTION 'FAIL manager can see another owner user record'; END IF;
  RAISE NOTICE 'PASS 2 — manager is restricted to assigned outlet and cannot see owner';
END $$;
RESET ROLE;

-- Scenario 3: another organization owner sees only its own organization's rows.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000003',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000003","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000003"}',true);

DO $$
DECLARE n integer;
BEGIN
  SELECT count(*) INTO n FROM public.rls_prompt03_test_transactions;
  IF n <> 1 THEN RAISE EXCEPTION 'FAIL organization isolation: expected 1, got %', n; END IF;
  RAISE NOTICE 'PASS 3 — no cross-tenant transaction visibility';
END $$;
RESET ROLE;

-- Scenario 4: platform admin gets subscription data and aggregate metrics only.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000004',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000004","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000004"}',true);

DO $$
DECLARE tx_count integer; pay_count integer; sub_count integer; aggregate_total bigint;
BEGIN
  SELECT count(*) INTO tx_count FROM public.rls_prompt03_test_transactions;
  SELECT count(*) INTO pay_count FROM public.payments;
  SELECT count(*) INTO sub_count FROM public.subscriptions;
  SELECT COALESCE(sum(matched_amount_xaf),0) INTO aggregate_total
    FROM public.admin_subscription_summary();
  IF tx_count <> 0 THEN RAISE EXCEPTION 'FAIL platform admin saw % transaction rows', tx_count; END IF;
  IF pay_count <> 0 THEN RAISE EXCEPTION 'FAIL platform admin saw % payment-detail rows', pay_count; END IF;
  IF sub_count <> 5 THEN RAISE EXCEPTION 'FAIL admin subscription visibility: expected 5, got %', sub_count; END IF;
  IF aggregate_total <> 1000 THEN RAISE EXCEPTION 'FAIL admin aggregate amount: expected 1000, got %', aggregate_total; END IF;
  RAISE NOTICE 'PASS 4 — platform admin sees subscriptions and aggregated 1,000 XAF, not transaction details';
END $$;
RESET ROLE;

-- Scenario 5a: sales rep cannot read transaction or payment rows, even with outlet role.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000005',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000005","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000005"}',true);

DO $$
DECLARE tx_count integer; pay_count integer;
BEGIN
  SELECT count(*) INTO tx_count FROM public.rls_prompt03_test_transactions;
  SELECT count(*) INTO pay_count FROM public.payments;
  IF tx_count <> 0 OR pay_count <> 0 THEN RAISE EXCEPTION 'FAIL sales rep transaction access: tx %, payments %', tx_count, pay_count; END IF;
  RAISE NOTICE 'PASS 5a — sales representative has no transaction or payment detail access';
END $$;
RESET ROLE;

-- Scenario 5b: partner cannot read transaction or payment rows, even with outlet role.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000006',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000006","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000006"}',true);

DO $$
DECLARE tx_count integer; pay_count integer;
BEGIN
  SELECT count(*) INTO tx_count FROM public.rls_prompt03_test_transactions;
  SELECT count(*) INTO pay_count FROM public.payments;
  IF tx_count <> 0 OR pay_count <> 0 THEN RAISE EXCEPTION 'FAIL partner transaction access: tx %, payments %', tx_count, pay_count; END IF;
  RAISE NOTICE 'PASS 5b — partner has no transaction or payment detail access';
END $$;
RESET ROLE;

-- Scenario 6: past-due subscription remains usable inside its 7-day grace period.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000008',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000008","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000008"}',true);

DO $$
DECLARE n integer;
BEGIN
  IF NOT private.can_access_transaction_scope(
    '20000000-0000-4000-8000-000000000004','kiosko','30000000-0000-4000-8000-000000000005'
  ) THEN RAISE EXCEPTION 'FAIL grace period should allow access'; END IF;
  SELECT count(*) INTO n FROM public.rls_prompt03_test_transactions;
  IF n <> 1 THEN RAISE EXCEPTION 'FAIL grace-period row count: expected 1, got %', n; END IF;
  RAISE NOTICE 'PASS 6 — expired by 2 days with 7 grace days remains accessible';
END $$;
RESET ROLE;

-- Scenario 7: beyond grace, business data is hidden and writes are denied, but
-- the subscription/payment screen and "J'ai payé" acknowledgement remain usable.
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000007',true);
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000007","role":"authenticated","session_id":"a0000000-0000-4000-8000-000000000007"}',true);

DO $$
DECLARE n integer; claim_id uuid; affected integer;
BEGIN
  IF private.can_access_transaction_scope(
    '20000000-0000-4000-8000-000000000003','kiosko','30000000-0000-4000-8000-000000000004'
  ) THEN RAISE EXCEPTION 'FAIL expired subscription must deny app data'; END IF;
  SELECT count(*) INTO n FROM public.rls_prompt03_test_transactions;
  IF n <> 0 THEN RAISE EXCEPTION 'FAIL expired user saw % transaction rows', n; END IF;
  SELECT count(*) INTO n FROM public.subscriptions
    WHERE id='70000000-0000-4000-8000-000000000004';
  IF n <> 1 THEN RAISE EXCEPTION 'FAIL expired user cannot see own subscription/payment screen'; END IF;
  IF NOT private.can_open_payment_screen(
    '20000000-0000-4000-8000-000000000003','kiosko','30000000-0000-4000-8000-000000000004'
  ) THEN RAISE EXCEPTION 'FAIL payment screen should remain accessible'; END IF;

  UPDATE public.rls_prompt03_test_transactions
  SET amount_xaf=9999
  WHERE organization_id='20000000-0000-4000-8000-000000000003';
  GET DIAGNOSTICS affected = ROW_COUNT;
  IF affected <> 0 THEN RAISE EXCEPTION 'FAIL expired user updated % transaction rows', affected; END IF;

  BEGIN
    INSERT INTO public.rls_prompt03_test_transactions (organization_id,outlet_id,app_code,description,amount_xaf)
    VALUES ('20000000-0000-4000-8000-000000000003','30000000-0000-4000-8000-000000000004','kiosko','forbidden expired write',10);
    RAISE EXCEPTION 'FAIL expired user inserted a transaction';
  EXCEPTION WHEN insufficient_privilege THEN
    NULL;
  END;

  claim_id := public.acknowledge_payment('70000000-0000-4000-8000-000000000004');
  IF claim_id IS NULL THEN RAISE EXCEPTION 'FAIL payment acknowledgement returned NULL'; END IF;
  RAISE NOTICE 'PASS 7 — expired beyond grace is blocked; subscription screen and J''ai payé remain available';
END $$;
RESET ROLE;

-- Verify that the payment acknowledgement created a claim but did not create
-- or confirm a payment record. The check runs as the local migration owner.
DO $$
DECLARE claim_count integer; confirmed_payment_count integer; audit_count integer; acknowledged_at timestamptz;
BEGIN
  SELECT count(*) INTO claim_count FROM public.payment_claims
  WHERE subscription_id='70000000-0000-4000-8000-000000000004' AND status='submitted';
  SELECT count(*) INTO confirmed_payment_count FROM public.payments
  WHERE subscription_id='70000000-0000-4000-8000-000000000004';
  SELECT count(*) INTO audit_count FROM public.audit_log
  WHERE entity_table='subscriptions'
    AND entity_id='70000000-0000-4000-8000-000000000004'
    AND action='payment.acknowledged';
  SELECT payment_acknowledged_at INTO acknowledged_at FROM public.subscriptions
  WHERE id='70000000-0000-4000-8000-000000000004';
  IF claim_count <> 1 THEN RAISE EXCEPTION 'FAIL expected one payment claim, got %', claim_count; END IF;
  IF confirmed_payment_count <> 0 THEN RAISE EXCEPTION 'FAIL acknowledgement created a payment row'; END IF;
  IF audit_count <> 1 THEN RAISE EXCEPTION 'FAIL expected one payment acknowledgement audit row, got %', audit_count; END IF;
  IF acknowledged_at IS NULL THEN RAISE EXCEPTION 'FAIL subscription payment acknowledgement timestamp not set'; END IF;
  RAISE NOTICE 'PASS 8 — button records a claim, timestamp and audit event; no payment is confirmed';
END $$;

SELECT extensions.ok(true, 'Prompt 0.3 RLS scenarios passes');
SELECT * FROM extensions.finish();
ROLLBACK;
