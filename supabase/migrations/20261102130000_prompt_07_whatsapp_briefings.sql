-- Kiosko Prompt 0.7 — editable WhatsApp templates and local briefing schedules.
-- PREPARED ONLY. Apply after prompts 0.2–0.6 on a disposable PostgreSQL 17 database.
-- Briefing section content stays on the Android device; only preferences and templates sync.
BEGIN;

CREATE TABLE public.briefing_preferences (
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  app public.kiosko_app_key NOT NULL,
  morning_enabled boolean NOT NULL DEFAULT true,
  morning_time time without time zone NOT NULL DEFAULT TIME '07:00',
  evening_enabled boolean NOT NULL DEFAULT true,
  evening_time time without time zone NOT NULL DEFAULT TIME '18:00',
  timezone text NOT NULL DEFAULT 'Africa/Douala',
  locale text NOT NULL DEFAULT 'fr' CHECK (locale IN ('fr','en')),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  PRIMARY KEY (user_id, app),
  CONSTRAINT briefing_preferences_timezone_nonblank CHECK (length(trim(timezone)) BETWEEN 1 AND 80)
);
CREATE INDEX briefing_preferences_app_active_idx
  ON public.briefing_preferences(app, updated_at DESC)
  WHERE deleted_at IS NULL;

CREATE TABLE public.whatsapp_message_templates (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  app public.kiosko_app_key NOT NULL,
  template_key text NOT NULL CHECK (template_key IN ('payment_reminder','morning_briefing','evening_briefing')),
  locale text NOT NULL CHECK (locale IN ('fr','en')),
  body_template text NOT NULL,
  template_version bigint NOT NULL DEFAULT 1 CHECK (template_version > 0),
  updated_at timestamptz NOT NULL DEFAULT now(),
  deleted_at timestamptz,
  CONSTRAINT whatsapp_template_length CHECK (length(trim(body_template)) BETWEEN 1 AND 4096),
  CONSTRAINT whatsapp_template_no_secret_terms CHECK (
    body_template !~* E'\\m(pin|otp|passcode|password|mot de passe|code secret|one time password|one time code|verification code|security code|code de verification|code de validation|code de connexion|token)\\M'
  ),
  CONSTRAINT whatsapp_template_no_numbered_auth_code CHECK (
    body_template !~* E'\\m(pin|otp|code|verification code|security code)\\s*[:#= -]?\\s*[0-9]{4,8}\\M'
  ),
  UNIQUE (user_id, app, template_key, locale)
);
CREATE INDEX whatsapp_templates_user_app_idx
  ON public.whatsapp_message_templates(user_id, app, locale)
  WHERE deleted_at IS NULL;

ALTER TABLE public.briefing_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.whatsapp_message_templates ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.briefing_preferences, public.whatsapp_message_templates FROM PUBLIC, anon;
GRANT SELECT, INSERT, UPDATE ON TABLE public.briefing_preferences, public.whatsapp_message_templates TO authenticated;

CREATE POLICY briefing_preferences_select_own_active_app
  ON public.briefing_preferences FOR SELECT TO authenticated
  USING (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  );
CREATE POLICY briefing_preferences_insert_own_active_app
  ON public.briefing_preferences FOR INSERT TO authenticated
  WITH CHECK (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  );
CREATE POLICY briefing_preferences_update_own_active_app
  ON public.briefing_preferences FOR UPDATE TO authenticated
  USING (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  )
  WITH CHECK (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  );

CREATE POLICY whatsapp_templates_select_own_active_app
  ON public.whatsapp_message_templates FOR SELECT TO authenticated
  USING (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  );
CREATE POLICY whatsapp_templates_insert_own_active_app
  ON public.whatsapp_message_templates FOR INSERT TO authenticated
  WITH CHECK (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  );
CREATE POLICY whatsapp_templates_update_own_active_app
  ON public.whatsapp_message_templates FOR UPDATE TO authenticated
  USING (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  )
  WITH CHECK (
    user_id = (SELECT private.current_user_record_id())
    AND (SELECT private.user_has_active_app(app::text))
    AND deleted_at IS NULL
  );

CREATE TRIGGER briefing_preferences_set_updated_at
  BEFORE UPDATE ON public.briefing_preferences
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER whatsapp_message_templates_set_updated_at
  BEFORE UPDATE ON public.whatsapp_message_templates
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

COMMENT ON TABLE public.briefing_preferences IS
  'Per-user/app morning 07:00 and configurable evening local briefing schedule. Briefing data remains on-device.';
COMMENT ON TABLE public.whatsapp_message_templates IS
  'User-editable French/English WhatsApp templates. The Android client performs a second credential filter after variable interpolation.';
COMMENT ON COLUMN public.whatsapp_message_templates.body_template IS
  'Allowed variables: {{name}}, {{amount}}, {{date}}, {{app}}, {{summary}}. No recipient phone number is stored in the generated wa.me URL.';

COMMIT;
