import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const headers = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Cache-Control": "no-store" };
const reply = (status: number, value: unknown) => new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return reply(405, { error: "METHOD_NOT_ALLOWED" });
  const authorization = request.headers.get("Authorization");
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  if (!authorization || !authorization.startsWith("Bearer ") || !url || !anon) return reply(401, { error: "AUTH_REQUIRED" });
  const client = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false }, global: { headers: { Authorization: authorization } } });
  const auth = await client.auth.getUser();
  if (auth.error || !auth.data.user) return reply(401, { error: "INVALID_SESSION" });
  let body: any;
  try { body = await request.json(); } catch { return reply(400, { error: "INVALID_JSON" }); }
  if (!body || body.ai_consent !== true || body.schema_version !== 1) return reply(400, { error: "EXPLICIT_AI_CONSENT_REQUIRED" });
  const provider = String(body.provider || "");
  const message = String(body.redacted_message || "");
  const sender = String(body.sender_label || "");
  const service = String(body.service_hint || "");
  if (!["gemini", "groq", "openrouter"].includes(provider) || !message || message.length > 4000 || !sender || sender.length > 80 || !service) return reply(400, { error: "INVALID_REQUEST" });
  if (/[0-9]{8,}/.test(message) || /(?:otp|pin|code secret|mot de passe)/i.test(message) || /[0-9]{8,}/.test(sender)) return reply(400, { error: "POSSIBLE_PII_OR_SECRET_DATA" });
  return reply(503, { error: "PROVIDER_NOT_CONFIGURED", mode: "local_only" });
});
