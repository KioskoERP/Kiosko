import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";
const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "GET, OPTIONS", "Cache-Control": "no-store" };
const respond = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });
Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "GET") return respond(405, { error: "METHOD_NOT_ALLOWED" });
  const authorization = request.headers.get("Authorization"), url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY");
  if (!authorization?.startsWith("Bearer ") || !url || !anon) return respond(401, { error: "AUTHENTICATION_REQUIRED" });
  const caller = createClient(url, anon, { auth: { persistSession: false }, global: { headers: { Authorization: authorization } } });
  const { data: user, error: userError } = await caller.auth.getUser();
  if (userError || !user.user) return respond(401, { error: "INVALID_SESSION" });
  const { data, error } = await caller.rpc("list_manual_password_reset_requests");
  if (error) return respond(403, { error: "PLATFORM_ADMIN_REQUIRED" });
  return respond(200, { requests: data ?? [] });
});
