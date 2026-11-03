-- Kiosko Prompt 0.2 — notifications, audit, app versions, parsers, support and backup registry.
-- PREPARED ONLY: RLS policies are designed in Prompt 0.3; no migration is applied here.
BEGIN;

DO $$ BEGIN
  CREATE TYPE public.kiosko_notification_status AS ENUM ('created','sent','received','read','action_done','failed');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
  CREATE TYPE public.kiosko_ticket_status AS ENUM ('open','in_progress','waiting_user','resolved','closed');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

CREATE TABLE public.notifications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  recipient_user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  app public.kiosko_app_key,
  event_key text NOT NULL,
  title_key text NOT NULL,
  body_key text NOT NULL,
  payload jsonb NOT NULL DEFAULT '{}'::jsonb,
  status public.kiosko_notification_status NOT NULL DEFAULT 'created',
  channel text NOT NULL CHECK (channel IN ('local','fcm','in_app','whatsapp_prepared')),
  created_at timestamptz NOT NULL DEFAULT now(),
  sent_at timestamptz,
  received_at timestamptz,
  read_at timestamptz,
  action_done_at timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT notifications_event_key_nonblank CHECK (length(trim(event_key)) > 0),
  CONSTRAINT notifications_title_key_nonblank CHECK (length(trim(title_key)) > 0),
  CONSTRAINT notifications_body_key_nonblank CHECK (length(trim(body_key)) > 0)
);
-- Event keys are unique per recipient for global events or per recipient/application.
CREATE UNIQUE INDEX notifications_global_event_unique
  ON public.notifications(recipient_user_id,event_key)
  WHERE app IS NULL AND deleted_at IS NULL;
CREATE UNIQUE INDEX notifications_app_event_unique
  ON public.notifications(recipient_user_id,app,event_key)
  WHERE app IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX notifications_inbox_idx
  ON public.notifications(recipient_user_id,created_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE public.notification_preferences (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  app public.kiosko_app_key,
  category text NOT NULL,
  enabled boolean NOT NULL DEFAULT true,
  quiet_hours_start time,
  quiet_hours_end time,
  locale text NOT NULL DEFAULT 'fr' CHECK (locale IN ('fr','en')),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT notification_preferences_category_nonblank CHECK (length(trim(category)) > 0),
  CONSTRAINT notification_preferences_quiet_hours_pair CHECK (
    (quiet_hours_start IS NULL AND quiet_hours_end IS NULL)
    OR (quiet_hours_start IS NOT NULL AND quiet_hours_end IS NOT NULL)
  )
);
CREATE UNIQUE INDEX notification_preferences_app_unique
  ON public.notification_preferences(user_id,app,category)
  WHERE app IS NOT NULL AND deleted_at IS NULL;
CREATE UNIQUE INDEX notification_preferences_global_unique
  ON public.notification_preferences(user_id,category)
  WHERE app IS NULL AND deleted_at IS NULL;

-- Append-only audit record: no soft delete and no update/delete trigger path.
CREATE TABLE public.audit_log (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  actor_user_id uuid REFERENCES public.users(id) ON DELETE RESTRICT,
  organization_id uuid REFERENCES public.organizations(id) ON DELETE RESTRICT,
  action text NOT NULL,
  entity_table text NOT NULL,
  entity_id text,
  occurred_at timestamptz NOT NULL DEFAULT now(),
  before_data jsonb,
  after_data jsonb,
  reason text,
  request_id uuid,
  device_id text,
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  CONSTRAINT audit_log_action_nonblank CHECK (length(trim(action)) > 0),
  CONSTRAINT audit_log_entity_table_nonblank CHECK (length(trim(entity_table)) > 0)
);
CREATE INDEX audit_log_entity_time_idx ON public.audit_log(entity_table,entity_id,occurred_at DESC);
CREATE INDEX audit_log_org_time_idx ON public.audit_log(organization_id,occurred_at DESC);
CREATE INDEX audit_log_actor_time_idx ON public.audit_log(actor_user_id,occurred_at DESC);

CREATE OR REPLACE FUNCTION public.reject_audit_log_mutation()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = pg_catalog
AS $$
BEGIN
  RAISE EXCEPTION 'audit_log is append-only; % is not permitted', TG_OP;
END;
$$;
CREATE TRIGGER audit_log_append_only
  BEFORE UPDATE OR DELETE ON public.audit_log
  FOR EACH ROW EXECUTE FUNCTION public.reject_audit_log_mutation();

CREATE TABLE public.app_versions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  app public.kiosko_app_key NOT NULL,
  version_name text NOT NULL,
  version_code bigint NOT NULL CHECK (version_code > 0),
  min_supported_version_code bigint NOT NULL DEFAULT 1,
  min_android_sdk integer NOT NULL DEFAULT 26 CHECK (min_android_sdk >= 1),
  target_sdk integer NOT NULL DEFAULT 36 CHECK (target_sdk >= min_android_sdk),
  release_channel text NOT NULL DEFAULT 'prod' CHECK (release_channel IN ('dev','staging','prod')),
  is_mandatory boolean NOT NULL DEFAULT false,
  release_notes jsonb NOT NULL DEFAULT '{}'::jsonb,
  apk_sha256 text,
  apk_size_bytes bigint CHECK (apk_size_bytes IS NULL OR apk_size_bytes >= 0),
  download_storage_key text,
  released_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT app_versions_name_nonblank CHECK (length(trim(version_name)) > 0),
  CONSTRAINT app_versions_min_version_valid CHECK (min_supported_version_code <= version_code),
  CONSTRAINT app_versions_apk_sha256_format CHECK (apk_sha256 IS NULL OR apk_sha256 ~ '^[0-9A-Fa-f]{64}$')
);
CREATE UNIQUE INDEX app_versions_app_code_unique
  ON public.app_versions(app,version_code) WHERE deleted_at IS NULL;
CREATE INDEX app_versions_latest_idx
  ON public.app_versions(app,release_channel,version_code DESC) WHERE deleted_at IS NULL;
CREATE INDEX app_versions_mandatory_idx
  ON public.app_versions(app,release_channel) WHERE is_mandatory AND deleted_at IS NULL;

CREATE TABLE public.parser_rules (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  app public.kiosko_app_key,
  provider_code text NOT NULL,
  version integer NOT NULL CHECK (version > 0),
  rule_name text NOT NULL,
  rule_definition jsonb NOT NULL,
  effective_from timestamptz NOT NULL DEFAULT now(),
  effective_until timestamptz,
  enabled boolean NOT NULL DEFAULT true,
  created_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT parser_rules_effective_window CHECK (effective_until IS NULL OR effective_until > effective_from),
  CONSTRAINT parser_rules_provider_nonblank CHECK (length(trim(provider_code)) > 0),
  CONSTRAINT parser_rules_name_nonblank CHECK (length(trim(rule_name)) > 0)
);
CREATE UNIQUE INDEX parser_rules_app_unique
  ON public.parser_rules(provider_code,app,version,rule_name)
  WHERE app IS NOT NULL AND deleted_at IS NULL;
CREATE UNIQUE INDEX parser_rules_global_unique
  ON public.parser_rules(provider_code,version,rule_name)
  WHERE app IS NULL AND deleted_at IS NULL;
CREATE INDEX parser_rules_lookup_idx
  ON public.parser_rules(provider_code,app,enabled,effective_from DESC) WHERE deleted_at IS NULL;

CREATE TABLE public.support_tickets (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  client_id uuid REFERENCES public.clients(id) ON DELETE SET NULL,
  created_by uuid NOT NULL REFERENCES public.users(id) ON DELETE RESTRICT,
  app public.kiosko_app_key,
  subject text NOT NULL,
  description text NOT NULL,
  status public.kiosko_ticket_status NOT NULL DEFAULT 'open',
  priority text NOT NULL DEFAULT 'normal' CHECK (priority IN ('low','normal','high','critical')),
  assigned_to uuid REFERENCES public.users(id) ON DELETE SET NULL,
  resolved_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT support_tickets_subject_nonblank CHECK (length(trim(subject)) > 0),
  CONSTRAINT support_tickets_description_nonblank CHECK (length(trim(description)) > 0)
);
CREATE INDEX support_tickets_queue_idx
  ON public.support_tickets(status,priority,created_at) WHERE deleted_at IS NULL;
CREATE INDEX support_tickets_client_idx ON public.support_tickets(client_id,created_at DESC) WHERE client_id IS NOT NULL;

CREATE TABLE public.backups (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  backup_scope text NOT NULL,
  storage_reference text NOT NULL,
  status text NOT NULL CHECK (status IN ('planned','running','succeeded','failed','verified')),
  started_at timestamptz,
  completed_at timestamptz,
  verified_at timestamptz,
  checksum_sha256 text,
  size_bytes bigint CHECK (size_bytes IS NULL OR size_bytes >= 0),
  initiated_by uuid REFERENCES public.users(id) ON DELETE SET NULL,
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT backups_scope_nonblank CHECK (length(trim(backup_scope)) > 0),
  CONSTRAINT backups_storage_reference_nonblank CHECK (length(trim(storage_reference)) > 0),
  CONSTRAINT backups_checksum_sha256_format CHECK (checksum_sha256 IS NULL OR checksum_sha256 ~ '^[0-9A-Fa-f]{64}$'),
  CONSTRAINT backups_time_order CHECK (
    (completed_at IS NULL OR started_at IS NULL OR completed_at >= started_at)
    AND (verified_at IS NULL OR completed_at IS NULL OR verified_at >= completed_at)
  )
);
CREATE INDEX backups_status_time_idx ON public.backups(status,created_at DESC) WHERE deleted_at IS NULL;

CREATE TRIGGER notifications_set_updated_at BEFORE UPDATE ON public.notifications
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER notification_preferences_set_updated_at BEFORE UPDATE ON public.notification_preferences
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER app_versions_set_updated_at BEFORE UPDATE ON public.app_versions
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER parser_rules_set_updated_at BEFORE UPDATE ON public.parser_rules
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER support_tickets_set_updated_at BEFORE UPDATE ON public.support_tickets
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER backups_set_updated_at BEFORE UPDATE ON public.backups
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_versions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.parser_rules ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.support_tickets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.backups ENABLE ROW LEVEL SECURITY;

COMMENT ON TABLE public.audit_log IS 'Append-only audit trail; RLS policies are defined in Prompt 0.3.';
COMMENT ON COLUMN public.backups.storage_reference IS 'Private storage object key/path only; never store service secrets or durable signed URLs.';
COMMENT ON COLUMN public.parser_rules.rule_definition IS 'Versioned parsing definition; never contains raw SMS, PIN, OTP or personal message content.';
COMMENT ON COLUMN public.app_versions.download_storage_key IS 'Private object key resolved by an authorized delivery service; not a public or signed URL.';

-- Deny API roles until Prompt 0.3 defines least-privilege grants and policies.
REVOKE ALL ON TABLE
  public.notifications, public.notification_preferences, public.audit_log,
  public.app_versions, public.parser_rules, public.support_tickets, public.backups
FROM anon, authenticated;

COMMIT;
