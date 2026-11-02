import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Cache-Control": "no-store",
};
const reply = (status: number, value: unknown) => new Response(JSON.stringify(value), {
  status, headers: { ...headers, "Content-Type": "application/json" },
});
const apps = ["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"];
const fingerprint = /^[0-9A-Fa-f]{64}$/;
const devicePattern = /^[0-9a-f]{64}$/;

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return reply(405, { error: "METHOD_NOT_ALLOWED" });
  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return reply(400, { error: "INVALID_JSON" }); }
  const app = String(body.app ?? "");
  const current = Number(body.current_version_code);
  const certificate = String(body.apk_signature_sha256 ?? "").toUpperCase();
  const deviceId = String(body.device_id ?? "");
  if (!apps.includes(app) || !Number.isSafeInteger(current) || current < 1 ||
      !fingerprint.test(certificate) || !devicePattern.test(deviceId)) {
    return reply(400, { error: "BUILD_ATTESTATION_REQUIRED" });
  }
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) return reply(503, { error: "VERSION_SERVICE_UNAVAILABLE" });
  const db = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: installed, error: installedError } = await db.from("app_versions")
    .select("version_code,signing_certificate_sha256")
    .eq("app", app).eq("release_channel", "prod").eq("version_code", current)
    .is("deleted_at", null).maybeSingle();
  const [specificKeys, globalKeys] = await Promise.all([
    db.from("apk_signing_keys").select("certificate_sha256").eq("app", app).is("revoked_at", null),
    db.from("apk_signing_keys").select("certificate_sha256").is("app", null).is("revoked_at", null),
  ]);
  if (installedError || specificKeys.error || globalKeys.error) return reply(503, { error: "SIGNATURE_POLICY_UNAVAILABLE" });
  const activeKeys = [...(specificKeys.data ?? []), ...(globalKeys.data ?? [])]
    .map((item) => String(item.certificate_sha256 ?? "").toUpperCase());
  let incidentCode: string | null = null;
  if (!installed) incidentCode = "UNKNOWN_APP_VERSION";
  else if (String(installed.signing_certificate_sha256 ?? "").toUpperCase() !== certificate) {
    incidentCode = "APK_VERSION_CERTIFICATE_MISMATCH";
  } else if (!activeKeys.includes(certificate)) incidentCode = "UNKNOWN_APK_SIGNATURE";
  if (incidentCode) {
    const { error: incidentError } = await db.from("app_signature_incidents").insert({
      app, device_id: deviceId, reported_certificate_sha256: certificate,
      reported_version_code: current, incident_code: incidentCode,
      metadata: { source: "app-version-check" },
    });
    if (incidentError) return reply(503, { error: "BUILD_POLICY_INCIDENT_LOG_FAILED" });
    return reply(403, { error: incidentCode });
  }
  const { data, error } = await db.from("app_versions")
    .select("version_name,version_code,min_supported_version_code,is_mandatory,apk_sha256,signing_certificate_sha256,download_url,release_notes")
    .eq("app", app).eq("release_channel", "prod").is("deleted_at", null)
    .order("version_code", { ascending: false }).limit(1).maybeSingle();
  if (error || !data) return reply(503, { error: "NO_RELEASE_METADATA" });
  if (!/^https:\/\//.test(String(data.download_url ?? "")) ||
      !fingerprint.test(String(data.apk_sha256 ?? "")) ||
      !fingerprint.test(String(data.signing_certificate_sha256 ?? "")) ||
      Number(data.min_supported_version_code) > Number(data.version_code)) {
    return reply(503, { error: "RELEASE_METADATA_INCOMPLETE" });
  }
  return reply(200, {
    ...data,
    update_available: current < data.version_code,
    update_required: current < data.min_supported_version_code || (data.is_mandatory && current < data.version_code),
  });
});
