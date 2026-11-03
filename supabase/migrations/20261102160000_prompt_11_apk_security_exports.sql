-- Prompt 0.11 — APK signing enforcement and export provenance. PREPARED ONLY.
BEGIN;
CREATE TABLE IF NOT EXISTS public.apk_signing_keys (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  app public.kiosko_app_key,
  certificate_sha256 text NOT NULL,
  label text NOT NULL,
  valid_from timestamptz NOT NULL DEFAULT now(),
  revoked_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK(certificate_sha256 ~ '^[0-9A-Fa-f]{64}$'), CHECK(length(trim(label))>0)
);
-- PostgreSQL cannot use an enum-to-text cast in an immutable index expression.
-- Split global keys from app-scoped keys to preserve NULL/global semantics without a sentinel.
DROP INDEX IF EXISTS public.apk_signing_keys_active_unique;
CREATE UNIQUE INDEX IF NOT EXISTS apk_signing_keys_active_global_unique
  ON public.apk_signing_keys(lower(certificate_sha256))
  WHERE app IS NULL AND revoked_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS apk_signing_keys_active_app_unique
  ON public.apk_signing_keys(app,lower(certificate_sha256))
  WHERE app IS NOT NULL AND revoked_at IS NULL;
CREATE TABLE IF NOT EXISTS public.app_signature_incidents (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  app public.kiosko_app_key NOT NULL,
  device_id text NOT NULL,
  user_auth_id uuid,
  reported_certificate_sha256 text NOT NULL,
  reported_version_code bigint NOT NULL,
  incident_code text NOT NULL,
  occurred_at timestamptz NOT NULL DEFAULT now(),
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX IF NOT EXISTS app_signature_incidents_time_idx ON public.app_signature_incidents(occurred_at DESC);
ALTER TABLE public.apk_signing_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_signature_incidents ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.apk_signing_keys,public.app_signature_incidents FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE public.apk_signing_keys TO service_role;
GRANT INSERT,SELECT ON TABLE public.app_signature_incidents TO service_role;

ALTER TABLE public.app_versions
  ADD COLUMN IF NOT EXISTS signing_certificate_sha256 text,
  ADD COLUMN IF NOT EXISTS download_url text,
  ADD COLUMN IF NOT EXISTS release_channel_note text;
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='app_versions_cert_sha256_format') THEN
    ALTER TABLE public.app_versions ADD CONSTRAINT app_versions_cert_sha256_format
      CHECK (signing_certificate_sha256 IS NULL OR signing_certificate_sha256 ~ '^[0-9A-Fa-f]{64}$');
  END IF;
END $$;
-- Signed release registration is one transaction: key, release metadata and audit
-- are committed together or not at all.
CREATE OR REPLACE FUNCTION private.admin_register_signed_release(
  p_actor_user_id uuid,
  p_app public.kiosko_app_key,
  p_version_name text,
  p_version_code bigint,
  p_min_supported_version_code bigint,
  p_is_mandatory boolean,
  p_apk_sha256 text,
  p_certificate_sha256 text,
  p_download_url text,
  p_release_notes jsonb,
  p_apk_size_bytes bigint,
  p_signing_label text
) RETURNS uuid
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = '' AS $$
DECLARE v_release_id uuid; v_actor_is_admin boolean;
BEGIN
  SELECT EXISTS (
    SELECT 1 FROM public.user_roles ur JOIN public.roles r ON r.id=ur.role_id
    WHERE ur.user_id=p_actor_user_id AND ur.organization_id IS NULL
      AND ur.outlet_id IS NULL AND ur.revoked_at IS NULL AND r.code='platform_admin'
  ) INTO v_actor_is_admin;
  IF NOT v_actor_is_admin THEN RAISE EXCEPTION 'GLOBAL_ADMIN_REQUIRED' USING ERRCODE='42501'; END IF;
  IF EXISTS (
    SELECT 1 FROM public.app_versions v
    WHERE v.app=p_app AND v.release_channel='prod' AND v.deleted_at IS NULL
      AND v.version_code >= p_version_code
  ) THEN
    RAISE EXCEPTION 'RELEASE_VERSION_MUST_INCREASE' USING ERRCODE='23505';
  END IF;
  IF p_version_code IS NULL OR p_version_code<1 OR p_min_supported_version_code<1
     OR p_min_supported_version_code>p_version_code
     OR COALESCE(length(trim(p_version_name)),0)=0
     OR COALESCE(p_apk_sha256,'') !~ '^[0-9A-Fa-f]{64}$'
     OR COALESCE(p_certificate_sha256,'') !~ '^[0-9A-Fa-f]{64}$'
     OR COALESCE(p_download_url,'') !~ '^https://[^[:space:]]+$'
     OR (p_apk_size_bytes IS NOT NULL AND p_apk_size_bytes<1)
     OR COALESCE(length(trim(p_signing_label)),0)=0 THEN
    RAISE EXCEPTION 'SIGNED_RELEASE_METADATA_INVALID' USING ERRCODE='22023';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.apk_signing_keys k
    WHERE k.revoked_at IS NULL
      AND lower(k.certificate_sha256)=lower(p_certificate_sha256)
      AND (k.app=p_app OR k.app IS NULL)
  ) THEN
    INSERT INTO public.apk_signing_keys(app,certificate_sha256,label,valid_from)
      VALUES(p_app,upper(p_certificate_sha256),trim(p_signing_label),now());
  END IF;
  INSERT INTO public.app_versions(
    app,version_name,version_code,min_supported_version_code,release_channel,
    is_mandatory,apk_sha256,apk_size_bytes,signing_certificate_sha256,
    download_url,release_notes,release_channel_note,released_at
  ) VALUES (
    p_app,trim(p_version_name),p_version_code,p_min_supported_version_code,'prod',
    COALESCE(p_is_mandatory,false),upper(p_apk_sha256),p_apk_size_bytes,
    upper(p_certificate_sha256),trim(p_download_url),COALESCE(p_release_notes,'{}'::jsonb),
    'Locally signed APK; release metadata registered by an administrator.',now()
  ) RETURNING id INTO v_release_id;
  INSERT INTO public.admin_audit_events(actor_user_id,action,entity_type,entity_id,reason,after_data)
    VALUES(p_actor_user_id,'app_version.registered','app_version',v_release_id::text,
      'Signed release metadata registered',jsonb_build_object(
        'app',p_app,'version_code',p_version_code,'minimum_version_code',p_min_supported_version_code,
        'apk_sha256',upper(p_apk_sha256),'certificate_sha256',upper(p_certificate_sha256),
        'download_url',trim(p_download_url)
      ));
  RETURN v_release_id;
END $$;
REVOKE ALL ON FUNCTION private.admin_register_signed_release(uuid,public.kiosko_app_key,text,bigint,bigint,boolean,text,text,text,jsonb,bigint,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION private.admin_register_signed_release(uuid,public.kiosko_app_key,text,bigint,bigint,boolean,text,text,text,jsonb,bigint,text) TO service_role;
CREATE OR REPLACE FUNCTION public.admin_register_signed_release(
  p_actor_user_id uuid,p_app public.kiosko_app_key,p_version_name text,p_version_code bigint,
  p_min_supported_version_code bigint,p_is_mandatory boolean,p_apk_sha256 text,
  p_certificate_sha256 text,p_download_url text,p_release_notes jsonb,p_apk_size_bytes bigint,p_signing_label text
) RETURNS uuid LANGUAGE sql VOLATILE SECURITY INVOKER SET search_path = '' AS $$
  SELECT private.admin_register_signed_release($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12);
$$;
REVOKE ALL ON FUNCTION public.admin_register_signed_release(uuid,public.kiosko_app_key,text,bigint,bigint,boolean,text,text,text,jsonb,bigint,text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_register_signed_release(uuid,public.kiosko_app_key,text,bigint,bigint,boolean,text,text,text,jsonb,bigint,text) TO service_role;

COMMIT;
