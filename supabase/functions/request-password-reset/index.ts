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
  if (!phonePattern.test(phone)) return respond(400, { error: "INVALID_PHONE" });

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: route, error: routeError } = await admin.rpc("get_password_reset_route", { p_phone_e164: phone });
  if (routeError) return respond(503, { error: "RESET_SERVICE_UNAVAILABLE" });
  if (route?.email) {
    const publicClient = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false } });
    const { error } = await publicClient.auth.resetPasswordForEmail(route.email);
    if (error) return respond(503, { error: "EMAIL_RESET_UNAVAILABLE" });
    return respond(200, { status: "REQUEST_ACCEPTED", message_key: "password_reset_request_accepted" });
  }
  await admin.rpc("create_manual_password_reset_request", { p_phone_e164: phone });
  // Generic response intentionally avoids revealing whether the phone is registered.
  return respond(200, { status: "REQUEST_ACCEPTED", message_key: "password_reset_request_accepted" });
});
