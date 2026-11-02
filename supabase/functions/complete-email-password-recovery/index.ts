import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";
const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Cache-Control": "no-store" };
const respond = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });
Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });
  const authorization = request.headers.get("Authorization");
  const url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!authorization?.startsWith("Bearer ") || !url || !anon || !service) return respond(401, { error: "AUTHENTICATION_REQUIRED" });
  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return respond(400, { error: "INVALID_JSON" }); }
  const password = String(body.new_password ?? "");
  if (password.length < 6 || password.length > 128) return respond(400, { error: "PASSWORD_MIN_LENGTH_6" });
  const userClient = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false }, global: { headers: { Authorization: authorization } } });
  const { data, error } = await userClient.auth.getUser();
  if (error || !data.user) return respond(401, { error: "INVALID_RECOVERY_SESSION" });
  const { error: updateError } = await userClient.auth.updateUser({ password });
  if (updateError) return respond(422, { error: "PASSWORD_RESET_FAILED" });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { error: finishError } = await admin.rpc("complete_email_password_recovery", { p_auth_user_id: data.user.id });
  if (finishError) return respond(500, { error: "PASSWORD_RESET_FINALIZATION_FAILED" });
  return respond(200, { status: "PASSWORD_RESET", next_action: "LOCAL_UNLOCK_SETUP" });
});
