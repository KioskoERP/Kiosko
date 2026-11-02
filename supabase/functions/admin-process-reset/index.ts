import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";
const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Cache-Control": "no-store" };
const respond = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });
const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#";
function newTemporaryPassword() {
  const bytes = crypto.getRandomValues(new Uint8Array(24));
  return Array.from(bytes, b => alphabet[b % alphabet.length]).join("");
}
Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });
  const authorization = request.headers.get("Authorization");
  const url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!authorization?.startsWith("Bearer ") || !url || !anon || !service) return respond(401, { error: "AUTHENTICATION_REQUIRED" });
  const caller = createClient(url, anon, { auth: { persistSession: false }, global: { headers: { Authorization: authorization } } });
  const admin = createClient(url, service, { auth: { persistSession: false } });
  const { data: userData, error: authError } = await caller.auth.getUser();
  if (authError || !userData.user) return respond(401, { error: "INVALID_SESSION" });
  const { data: allowed, error: permissionError } = await caller.rpc("can_provision_account", { p_organization_id: null, p_outlet_id: null, p_role_code: "owner" });
  if (permissionError || allowed !== true) return respond(403, { error: "PLATFORM_ADMIN_REQUIRED" });
  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return respond(400, { error: "INVALID_JSON" }); }
  if (body.identity_verified !== true || typeof body.request_id !== "string") return respond(400, { error: "MANUAL_IDENTITY_VERIFICATION_REQUIRED" });
  const { data: target, error: targetError } = await admin.rpc("get_manual_password_reset_target", { p_request_id: body.request_id });
  if (targetError || !target?.auth_user_id) return respond(404, { error: "RESET_REQUEST_NOT_FOUND" });
  const password = newTemporaryPassword();
  const { error: passwordError } = await admin.auth.admin.updateUserById(target.auth_user_id, { password });
  if (passwordError) return respond(422, { error: "PASSWORD_RESET_FAILED" });
  const { error: completedError } = await admin.rpc("complete_manual_password_reset", {
    p_request_id: body.request_id,
    p_admin_auth_user_id: userData.user.id,
  });
  if (completedError) return respond(500, { error: "RESET_AUDIT_FINALIZATION_FAILED" });
  return respond(200, {
    request_id: body.request_id,
    phone_e164: target.phone_e164,
    temporary_password: password,
    must_change_password: true,
    delivery: "HAND_TO_VERIFIED_USER_SECURELY_NO_SMS",
  });
});
