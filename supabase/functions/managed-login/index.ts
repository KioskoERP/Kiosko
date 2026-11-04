import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Cache-Control": "no-store" };
const respond = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });
const phonePattern = /^\+[1-9][0-9]{7,14}$/;
const appCodes = new Set(["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"]);

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });

  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return respond(500, { error: "SERVER_CONFIGURATION_ERROR" });

  let body: Record<string, unknown>;
  try {
    body = await request.json();
  } catch {
    return respond(400, { error: "INVALID_JSON" });
  }

  const phone = String(body.phone_e164 ?? "").trim();
  const password = String(body.password ?? "");
  const appCode = String(body.app_code ?? "");
  if (!phonePattern.test(phone) || password.length < 6 || password.length > 128 || !appCodes.has(appCode)) {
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

  // Authentication is deliberately completed before outlet selection or device registration.
  // The user's JWT, never service_role, is used for all account and outlet lookups.
  const authorization = `Bearer ${sessionData.session.access_token}`;
  const userClient = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: authorization } },
  });

  const { data: userData, error: userError } = await userClient.auth.getUser(sessionData.session.access_token);
  if (userError || !userData.user || userData.user.id !== sessionData.user.id) {
    await publicClient.auth.signOut({ scope: "local" });
    return respond(401, { error: "INVALID_SESSION" });
  }

  const { data: access, error: accessError } = await userClient.rpc("current_account_access_status");
  if (accessError) return respond(503, { error: "ACCOUNT_ACCESS_STATUS_UNAVAILABLE" });
  const accessStatus = Array.isArray(access) ? access[0] : access;
  if (!accessStatus) return respond(403, { error: "APPLICATION_ACCOUNT_NOT_PROVISIONED" });

  const baseSession = {
    access_token: sessionData.session.access_token,
    refresh_token: sessionData.session.refresh_token,
    expires_at: sessionData.session.expires_at,
    user_id: sessionData.user.id,
    must_change_password: accessStatus.must_change_password === true,
  };

  if (baseSession.must_change_password) {
    return respond(200, {
      ...baseSession,
      outlets: [],
      next_action: "CHANGE_PASSWORD",
    });
  }

  const { data: outlets, error: outletsError } = await userClient.rpc("list_my_app_outlets", {
    p_app_code: appCode,
  });
  if (outletsError) return respond(503, { error: "OUTLET_ACCESS_LOOKUP_UNAVAILABLE" });
  if (!Array.isArray(outlets) || outlets.length === 0) {
    return respond(403, { error: "NO_ACTIVE_APP_OUTLET_ACCESS" });
  }

  return respond(200, {
    ...baseSession,
    outlets,
    next_action: "SELECT_OUTLET",
  });
});
