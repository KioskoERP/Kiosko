import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";
const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Cache-Control": "no-store" };
const respond = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });
  const authorization = request.headers.get("Authorization");
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!authorization?.startsWith("Bearer ") || !url || !anon || !service) return respond(401, { error: "AUTHENTICATION_REQUIRED" });
  const userClient = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: authorization } },
  });
  const { data, error } = await userClient.auth.getUser();
  if (error || !data.user) return respond(401, { error: "INVALID_SESSION" });
  let payload: Record<string, unknown>;
  try { payload = await request.json(); } catch { return respond(400, { error: "INVALID_JSON" }); }
  const operations = payload.operations;
  const organizationId = typeof payload.organization_id === "string" ? payload.organization_id : "";
  const outletId = payload.outlet_id == null ? null : (typeof payload.outlet_id === "string" ? payload.outlet_id : "");
  const deviceId = typeof payload.device_id === "string" ? payload.device_id : "";
  const appCode = typeof payload.app_code === "string" ? payload.app_code : "";
  const appVersionCode = Number(payload.app_version_code);
  const certificate = typeof payload.apk_signature_sha256 === "string" ? payload.apk_signature_sha256.toUpperCase() : "";
  if (!organizationId || !deviceId || !["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"].includes(appCode) || outletId === "") return respond(400, { error: "INVALID_SYNC_SCOPE" });
  if (!Number.isSafeInteger(appVersionCode) || appVersionCode < 1 || !/^[0-9A-F]{64}$/.test(certificate)) return respond(403, { error: "BUILD_ATTESTATION_REQUIRED" });
  if (!Array.isArray(operations) || operations.length < 1 || operations.length > 50) return respond(400, { error: "BATCH_SIZE_MUST_BE_1_TO_50" });

  // The JWT has already been verified by Auth. Its session_id is bound to the active device row by SQL.
  const token = authorization.slice("Bearer ".length);
  let sessionId: string;
  try {
    const payloadPart = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    const claims = JSON.parse(atob(payloadPart.padEnd(Math.ceil(payloadPart.length / 4) * 4, "=")));
    sessionId = String(claims.session_id ?? "");
  } catch { return respond(401, { error: "INVALID_SESSION_CLAIMS" }); }
  if (!sessionId) return respond(401, { error: "SESSION_ID_REQUIRED" });

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: allowedKeys, error: keyError } = await admin.from("apk_signing_keys").select("id").is("revoked_at", null).or(`app.eq.${appCode},app.is.null`).ilike("certificate_sha256", certificate).limit(1);
  const { data: knownVersion, error: knownVersionError } = await admin.from("app_versions").select("version_code,signing_certificate_sha256").eq("app", appCode).eq("version_code", appVersionCode).eq("release_channel", "prod").is("deleted_at", null).maybeSingle();
  const { data: latestVersion, error: latestVersionError } = await admin.from("app_versions").select("version_code,min_supported_version_code").eq("app", appCode).eq("release_channel", "prod").is("deleted_at", null).order("version_code", { ascending: false }).limit(1).maybeSingle();
  if (keyError || knownVersionError || latestVersionError) return respond(503, { error: "BUILD_POLICY_UNAVAILABLE" });
  let incidentCode: string | null = null;
  if (!allowedKeys?.length) incidentCode = "UNKNOWN_APK_SIGNATURE";
  else if (!knownVersion || !latestVersion) incidentCode = "UNREGISTERED_APP_VERSION";
  else if (String(knownVersion.signing_certificate_sha256 ?? "").toUpperCase() !== certificate) incidentCode = "APK_VERSION_CERTIFICATE_MISMATCH";
  else if (appVersionCode < Number(latestVersion.min_supported_version_code)) incidentCode = "MINIMUM_VERSION_REQUIRED";
  if (incidentCode) {
    const { error: incidentError } = await admin.from("app_signature_incidents").insert({ app: appCode, device_id: deviceId, user_auth_id: data.user.id, reported_certificate_sha256: certificate, reported_version_code: appVersionCode, incident_code: incidentCode, metadata: { organization_id: organizationId, outlet_id: outletId } });
    if (incidentError) return respond(503, { error: "BUILD_POLICY_INCIDENT_LOG_FAILED" });
    return respond(403, { error: incidentCode, update_required: incidentCode === "MINIMUM_VERSION_REQUIRED" });
  }
  const { data: result, error: syncError } = await admin.rpc("apply_sync_batch", {
    p_actor_auth_user_id: data.user.id,
    p_auth_session_id: sessionId,
    p_device_id: deviceId,
    p_organization_id: organizationId,
    p_outlet_id: outletId,
    p_app_code: appCode,
    p_operations: operations,
  });
  if (syncError) return respond(403, { error: "SYNC_NOT_ALLOWED", code: syncError.code ?? null });
  return respond(200, result);
});
