import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Cache-Control": "no-store",
};
const respond = (status: number, value: unknown) =>
  new Response(JSON.stringify(value), { status, headers: { ...headers, "Content-Type": "application/json" } });

type Cursor = { server_created_at: string; id: string };
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function decodeCursor(value: unknown): Cursor | null {
  if (value == null || value === "") return null;
  if (typeof value !== "string" || value.length > 512) throw new Error("INVALID_RECOVERY_CURSOR");
  try {
    const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
    const decoded = JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=")));
    if (typeof decoded.server_created_at !== "string" || !Number.isFinite(Date.parse(decoded.server_created_at)) ||
        typeof decoded.id !== "string" || !uuidPattern.test(decoded.id)) {
      throw new Error("INVALID_RECOVERY_CURSOR");
    }
    return { server_created_at: new Date(decoded.server_created_at).toISOString(), id: decoded.id };
  } catch {
    throw new Error("INVALID_RECOVERY_CURSOR");
  }
}

function encodeCursor(cursor: Cursor): string {
  return btoa(JSON.stringify(cursor)).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });

  const authorization = request.headers.get("Authorization") ?? "";
  if (!authorization.startsWith("Bearer ")) return respond(401, { error: "AUTHENTICATION_REQUIRED" });
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return respond(503, { error: "SERVER_CONFIGURATION_ERROR" });

  const userClient = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: authorization } },
  });
  const { data: authData, error: authError } = await userClient.auth.getUser();
  if (authError || !authData.user) return respond(401, { error: "INVALID_SESSION" });

  let body: Record<string, unknown>;
  try {
    const value = await request.json();
    if (typeof value !== "object" || value === null || Array.isArray(value)) return respond(400, { error: "INVALID_JSON" });
    body = value as Record<string, unknown>;
  } catch {
    return respond(400, { error: "INVALID_JSON" });
  }

  const deviceId = typeof body.device_id === "string" ? body.device_id.trim() : "";
  const appCode = typeof body.app_code === "string" ? body.app_code : "";
  const limitValue = Number(body.limit ?? 100);
  if (!deviceId || deviceId.length > 128 || appCode !== "kiosko" ||
      !Number.isInteger(limitValue) || limitValue < 1 || limitValue > 100) {
    return respond(400, { error: "INVALID_RECOVERY_SCOPE" });
  }

  let cursor: Cursor | null;
  try {
    cursor = decodeCursor(body.cursor);
  } catch {
    return respond(400, { error: "INVALID_RECOVERY_CURSOR" });
  }

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
  const claims = (() => {
    try {
      const part = authorization.slice("Bearer ".length).split(".")[1];
      const normalized = part.replace(/-/g, "+").replace(/_/g, "/");
      return JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="))) as Record<string, unknown>;
    } catch {
      return null;
    }
  })();
  const sessionId = typeof claims?.session_id === "string" ? claims.session_id : "";
  if (!sessionId) return respond(401, { error: "SESSION_ID_REQUIRED" });

  const { data: appUser, error: userError } = await admin
    .from("users")
    .select("id")
    .eq("auth_user_id", authData.user.id)
    .eq("status", "active")
    .is("deleted_at", null)
    .maybeSingle();
  if (userError || !appUser) return respond(403, { error: "APPLICATION_ACCOUNT_NOT_ACTIVE" });

  const { data: device, error: deviceError } = await admin
    .from("devices")
    .select("id,user_id,device_id,app,organization_id,outlet_id,auth_session_id")
    .eq("user_id", appUser.id)
    .eq("device_id", deviceId)
    .eq("app", "kiosko")
    .eq("auth_session_id", sessionId)
    .is("revoked_at", null)
    .is("deleted_at", null)
    .maybeSingle();
  if (deviceError || !device || !device.organization_id || !device.outlet_id) {
    return respond(403, { error: "DEVICE_SESSION_NOT_ACTIVE" });
  }

  const { data: assignments, error: assignmentError } = await admin
    .from("user_roles")
    .select("roles!inner(code)")
    .eq("user_id", appUser.id)
    .eq("organization_id", device.organization_id)
    .is("revoked_at", null)
    .or(`outlet_id.is.null,outlet_id.eq.${device.outlet_id}`);
  if (assignmentError) return respond(503, { error: "RECOVERY_PERMISSION_LOOKUP_FAILED" });
  const allowedRoles = new Set(["owner", "mother_account", "org_admin", "manager", "operator", "viewer"]);
  const hasReadRole = (assignments ?? []).some((row) => {
    const relation = row.roles as unknown;
    const values = Array.isArray(relation) ? relation : [relation];
    return values.some((value) => typeof value === "object" && value !== null &&
      allowedRoles.has(String((value as Record<string, unknown>).code ?? "")));
  });
  if (!hasReadRole) return respond(403, { error: "OUTLET_READ_PERMISSION_DENIED" });

  let query = admin
    .from("sync_documents_kiosko")
    .select("id,entity_type,entity_key,payload,server_version,server_created_at")
    .eq("organization_id", device.organization_id)
    .eq("outlet_id", device.outlet_id)
    .in("entity_type", ["sms_transaction", "sms_event_review", "accounting_opening"])
    .is("deleted_at", null)
    .order("server_created_at", { ascending: true })
    .order("id", { ascending: true })
    .limit(limitValue + 1);

  if (cursor) {
    query = query.or(
      `server_created_at.gt.${cursor.server_created_at},and(server_created_at.eq.${cursor.server_created_at},id.gt.${cursor.id})`,
    );
  }

  const { data: documents, error: recoveryError } = await query;
  if (recoveryError) return respond(503, { error: "SMS_RECOVERY_LOOKUP_FAILED" });

  const fetched = documents ?? [];
  const hasMore = fetched.length > limitValue;
  const rows = fetched.slice(0, limitValue);
  const last = rows.length > 0 ? rows[rows.length - 1] : null;
  return respond(200, {
    items: rows,
    has_more: hasMore,
    next_cursor: last ? encodeCursor({
      server_created_at: new Date(last.server_created_at).toISOString(),
      id: last.id,
    }) : null,
    server_time: new Date().toISOString(),
  });
});
