-- Run only after migrations 0.2–0.7 on a disposable PostgreSQL 17 database.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SELECT extensions.plan(1);

DO $$
DECLARE
  table_name text;
  policy_count integer;
BEGIN
  FOREACH table_name IN ARRAY ARRAY['briefing_preferences','whatsapp_message_templates'] LOOP
    IF to_regclass(format('public.%I', table_name)) IS NULL THEN
      RAISE EXCEPTION 'Missing Prompt 0.7 table public.%', table_name;
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
      WHERE n.nspname='public' AND c.relname=table_name AND c.relrowsecurity
    ) THEN RAISE EXCEPTION 'RLS is not enabled on public.%', table_name; END IF;
  END LOOP;

  SELECT count(*) INTO policy_count
  FROM pg_policy
  WHERE polrelid IN ('public.briefing_preferences'::regclass, 'public.whatsapp_message_templates'::regclass);
  IF policy_count <> 6 THEN RAISE EXCEPTION 'Expected 6 own-user/app RLS policies, got %', policy_count; END IF;

  IF NOT has_table_privilege('authenticated','public.briefing_preferences','SELECT')
     OR NOT has_table_privilege('authenticated','public.briefing_preferences','INSERT')
     OR NOT has_table_privilege('authenticated','public.briefing_preferences','UPDATE') THEN
    RAISE EXCEPTION 'Authenticated briefing preference grants incomplete';
  END IF;
  IF has_table_privilege('anon','public.briefing_preferences','SELECT')
     OR has_table_privilege('anon','public.whatsapp_message_templates','SELECT') THEN
    RAISE EXCEPTION 'Anonymous access must remain denied';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid='public.whatsapp_message_templates'::regclass
      AND conname='whatsapp_template_no_secret_terms'
  ) THEN RAISE EXCEPTION 'WhatsApp credential constraint missing'; END IF;

  RAISE NOTICE 'Prompt 0.7 schema/RLS contract: PASS';
END $$;

SELECT extensions.ok(true, 'Prompt 0.7 WhatsApp briefing contract passes');
SELECT * FROM extensions.finish();
