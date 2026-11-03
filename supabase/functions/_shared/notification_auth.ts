import { createClient, type SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

export const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Cache-Control": "no-store",
};
export const json = (status: number, value: unknown) =>
  new Response(JSON.stringify(value), { status, headers: { ...CORS_HEADERS, "Content-Type": "application/json" } });
export const cors = () => new Response("ok", { headers: CORS_HEADERS });

export function clients(authorization: string) {
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) throw new Error("SERVER_CONFIGURATION_MISSING");
  const user = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: authorization } },
  });
  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  return { user, admin, service };
}

export function jwtClaims(authorization: string): Record<string, unknown> {
  const token = authorization.slice("Bearer ".length);
  const part = token.split(".")[1];
  if (!part) throw new Error("INVALID_SESSION_CLAIMS");
  const normalized = part.replace(/-/g, "+").replace(/_/g, "/");
  return JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=")));
}

export async function authenticatedUser(user: SupabaseClient, authorization: string) {
  if (!authorization.startsWith("Bearer ")) throw new Error("AUTHENTICATION_REQUIRED");
  const { data, error } = await user.auth.getUser();
  if (error || !data.user) throw new Error("INVALID_SESSION");
  const claims = jwtClaims(authorization);
  const sessionId = typeof claims.session_id === "string" ? claims.session_id : "";
  if (!sessionId) throw new Error("SESSION_ID_REQUIRED");
  return { user: data.user, sessionId };
}

export async function activeSessionDevice(
  admin: SupabaseClient,
  authUserId: string,
  sessionId: string,
  deviceId: string,
) {
  const { data: appUser, error: appUserError } = await admin
    .from("users").select("id").eq("auth_user_id", authUserId).eq("status", "active").is("deleted_at", null).single();
  if (appUserError || !appUser) throw new Error("APPLICATION_ACCOUNT_NOT_ACTIVE");
  const { data: device, error } = await admin
    .from("devices").select("id,user_id,device_id,app,organization_id,outlet_id")
    .eq("user_id", appUser.id).eq("device_id", deviceId)
    .eq("auth_session_id", sessionId).is("revoked_at", null).is("deleted_at", null).single();
  if (error || !device) throw new Error("DEVICE_SESSION_NOT_ACTIVE");
  return { appUserId: appUser.id, device };
}

export function errorCode(error: unknown): string {
  const text = error instanceof Error ? error.message : "INTERNAL_ERROR";
  return /^[A-Z0-9_]{3,80}$/.test(text) ? text : "INTERNAL_ERROR";
}
