import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Cache-Control": "no-store" };
const respond = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });
const phonePattern = /^\+[1-9][0-9]{7,14}$/;

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return respond(500, { error: "SERVER_CONFIGURATION_ERROR" });
  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return respond(400, { error: "INVALID_JSON" }); }
  const phone = String(body.phone_e164 ?? "").trim();
  const password = String(body.password ?? "");
  const appCode = String(body.app_code ?? "");
  const deviceId = String(body.device_id ?? "");
  const organizationId = String(body.organization_id ?? "");
  const outletId = String(body.outlet_id ?? "");
  const versionCode = Number(body.app_version_code ?? 0);
  const apkSignature = body.apk_signature_sha256 == null ? null : String(body.apk_signature_sha256);
  if (!phonePattern.test(phone) || password.length < 6 || !deviceId || deviceId.length < 12 ||
      !organizationId || !outletId || !Number.isSafeInteger(versionCode) || versionCode <= 0 ||
      !["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"].includes(appCode)) {
    return respond(400, { error: "INVALID_LOGIN_REQUEST" });
  }

  const serviceClient = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: lockedUntil, error: lockError } = await serviceClient.rpc("get_login_lock", { p_phone_e164: phone });
  if (lockError) return respond(503, { error: "LOGIN_GUARD_UNAVAILABLE" });
  if (lockedUntil && new Date(lockedUntil).getTime() > Date.now()) {
    return respond(429, { error: "TEMPORARILY_LOCKED", retry_at: lockedUntil });
  }

  const publicClient = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: sessionData, error: loginError } = await publicClient.auth.signInWithPassword({ phone, password });
  if (loginError || !sessionData.session || !sessionData.user) {
    const { error: attemptError } = await serviceClient.rpc("record_login_result", { p_phone_e164: phone, p_succeeded: false });
    if (attemptError) return respond(503, { error: "LOGIN_GUARD_UNAVAILABLE" });
    return respond(401, { error: "INVALID_CREDENTIALS" });
  }
  const { error: clearError } = await serviceClient.rpc("record_login_result", { p_phone_e164: phone, p_succeeded: true });
  if (clearError) {
    await publicClient.auth.signOut({ scope: "local" });
    return respond(503, { error: "LOGIN_GUARD_UNAVAILABLE" });
  }

  const { data: device, error: deviceError } = await publicClient.rpc("register_current_device", {
    p_device_id: deviceId,
    p_app_code: appCode,
    p_organization_id: organizationId,
    p_outlet_id: outletId,
    p_app_version_code: versionCode,
    p_apk_signature_sha256: apkSignature,
  });
  if (deviceError) {
    await publicClient.auth.signOut({ scope: "local" });
    return respond(403, { error: "DEVICE_OR_SUBSCRIPTION_NOT_ALLOWED" });
  }
  const { data: access, error: accessError } = await publicClient.rpc("current_account_access_status");
  if (accessError) {
    await publicClient.auth.signOut({ scope: "local" });
    return respond(503, { error: "ACCOUNT_ACCESS_STATUS_UNAVAILABLE" });
  }
  const accessStatus = Array.isArray(access) ? access[0] : access;
  return respond(200, {
    access_token: sessionData.session.access_token,
    refresh_token: sessionData.session.refresh_token,
    expires_at: sessionData.session.expires_at,
    user_id: sessionData.user.id,
    device,
    must_change_password: accessStatus?.must_change_password === true,
    next_action: accessStatus?.must_change_password === true ? "CHANGE_PASSWORD" : "LOCAL_UNLOCK_SETUP",
  });
});
