import { activeSessionDevice, authenticatedUser, clients, cors, errorCode, json } from "../_shared/notification_auth.ts";

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return cors();
  if (request.method !== "POST") return json(405, { error: "METHOD_NOT_ALLOWED" });
  try {
    const authorization = request.headers.get("Authorization") ?? "";
    const { user, sessionId } = await authenticatedUser(clients(authorization).user, authorization);
    const { admin } = clients(authorization);
    const body = await request.json();
    const deviceId = typeof body.device_id === "string" ? body.device_id : "";
    const appCode = typeof body.app_code === "string" ? body.app_code : "";
    if (!deviceId || !["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"].includes(appCode)) {
      return json(400, { error: "INVALID_INBOX_SCOPE" });
    }
    const { appUserId, device } = await activeSessionDevice(admin, user.id, sessionId, deviceId);
    if (device.app !== appCode) return json(403, { error: "DEVICE_APP_MISMATCH" });
    const limit = Math.min(100, Math.max(1, Number(body.limit ?? 50) || 50));
    const before = typeof body.before === "string" ? body.before : null;
    let specificQuery = admin.from("notifications").select(
      "id,event_key,app,category,title_key,body_key,action_key,action_payload,is_critical,status,created_at,read_at,action_done_at",
    ).eq("recipient_user_id", appUserId).eq("app", appCode).is("deleted_at", null).order("created_at", { ascending: false }).limit(limit);
    let globalQuery = admin.from("notifications").select(
      "id,event_key,app,category,title_key,body_key,action_key,action_payload,is_critical,status,created_at,read_at,action_done_at",
    ).eq("recipient_user_id", appUserId).is("app", null).is("deleted_at", null).order("created_at", { ascending: false }).limit(limit);
    if (before) {
      specificQuery = specificQuery.lt("created_at", before);
      globalQuery = globalQuery.lt("created_at", before);
    }
    const preferencesQuery = admin.from("notification_preferences").select(
      "app,category,enabled,quiet_hours_start,quiet_hours_end,quiet_hours_timezone,updated_at",
    ).eq("user_id", appUserId).is("deleted_at", null).or(`app.eq.${appCode},app.is.null`);
    const [specific, global, preferences] = await Promise.all([specificQuery, globalQuery, preferencesQuery]);
    if (specific.error || global.error || preferences.error) throw new Error("NOTIFICATION_INBOX_LOOKUP_FAILED");
    const rows = [...(specific.data ?? []), ...(global.data ?? [])]
      .sort((left, right) => String(right.created_at).localeCompare(String(left.created_at)))
      .slice(0, limit);
    const ids = rows.map((row) => row.id);
    const { data: deliveryRows, error: deliveryError } = ids.length
      ? await admin.from("notification_deliveries").select("notification_id,state").eq("device_id", device.id).in("notification_id", ids)
      : { data: [], error: null };
    if (deliveryError) throw new Error("NOTIFICATION_DELIVERY_STATE_LOOKUP_FAILED");
    const deliveryState = new Map<string, string>(
      ((deliveryRows ?? []) as Array<{ notification_id: string; state: string }>).map((row) => [row.notification_id, row.state]),
    );
    const items = rows.map((row) => ({
      id: row.id,
      // Stable event key is shared with offline-created local events; callers must use opaque keys.
      event_key: row.event_key,
      app_code: row.app ?? appCode,
      category: row.category ?? "information",
      title_key: row.title_key,
      body_key: row.body_key,
      action_key: row.action_key,
      action_payload: row.action_payload ?? {},
      critical: row.is_critical === true || row.category === "critical",
      status: row.status,
      delivery_state: deliveryState.get(row.id) ?? null,
      created_at: row.created_at,
      read_at: row.read_at,
      action_done_at: row.action_done_at,
    }));
    return json(200, { items, preferences: preferences.data ?? [], server_time: new Date().toISOString() });
  } catch (error) { return json(401, { error: errorCode(error) }); }
});
