import { activeSessionDevice, authenticatedUser, clients, cors, errorCode, json } from "../_shared/notification_auth.ts";

const categories = new Set(["critical", "operations", "subscription", "information", "ai_coaching"]);
const apps = new Set(["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"]);
const validTime = (value: unknown) => value === null || (typeof value === "string" && /^(?:[01]\d|2[0-3]):[0-5]\d$/.test(value));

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
    const category = typeof body.category === "string" ? body.category : "";
    const enabled = body.enabled === true;
    const start = body.quiet_hours_start ?? null;
    const end = body.quiet_hours_end ?? null;
    const timezone = typeof body.quiet_hours_timezone === "string" ? body.quiet_hours_timezone : "Africa/Douala";
    if (!deviceId || !apps.has(appCode) || !categories.has(category)) return json(400, { error: "INVALID_PREFERENCE_SCOPE" });
    if (category === "critical" && !enabled) return json(400, { error: "CRITICAL_ALERTS_CANNOT_BE_DISABLED" });
    if (!validTime(start) || !validTime(end) || ((start === null) !== (end === null))) return json(400, { error: "INVALID_QUIET_HOURS" });
    try { new Intl.DateTimeFormat("en", { timeZone: timezone }); } catch { return json(400, { error: "INVALID_TIMEZONE" }); }
    const { appUserId, device } = await activeSessionDevice(admin, user.id, sessionId, deviceId);
    if (device.app !== appCode) return json(403, { error: "DEVICE_APP_MISMATCH" });
    const { data: existing, error: lookupError } = await admin.from("notification_preferences")
      .select("id").eq("user_id", appUserId).eq("app", appCode).eq("category", category).is("deleted_at", null).maybeSingle();
    if (lookupError) throw new Error("PREFERENCE_LOOKUP_FAILED");
    const values = { enabled, quiet_hours_start: start, quiet_hours_end: end, quiet_hours_timezone: timezone, updated_at: new Date().toISOString() };
    const write = existing?.id
      ? await admin.from("notification_preferences").update(values).eq("id", existing.id)
      : await admin.from("notification_preferences").insert({ user_id: appUserId, app: appCode, category, ...values });
    if (write.error) throw new Error("PREFERENCE_SAVE_FAILED");

    const { data: targetDevices, error: devicesError } = await admin.from("devices").select("id")
      .eq("user_id", appUserId).eq("app", appCode).eq("notifications_enabled", true)
      .is("revoked_at", null).is("deleted_at", null).not("fcm_token", "is", null);
    if (devicesError) throw new Error("PREFERENCE_DEVICE_LOOKUP_FAILED");
    const { data: pending, error: pendingError } = await admin.from("notifications").select("id")
      .eq("recipient_user_id", appUserId).eq("category", category).in("status", ["created", "sent"])
      .gte("created_at", new Date(Date.now() - 24 * 60 * 60_000).toISOString())
      .is("deleted_at", null).or(`app.eq.${appCode},app.is.null`)
      .order("created_at", { ascending: false }).limit(100);
    if (pendingError) throw new Error("PREFERENCE_PENDING_LOOKUP_FAILED");
    for (const target of targetDevices ?? []) {
      for (const row of pending ?? []) {
        const { data: previous, error: previousError } = await admin.from("notification_deliveries")
          .select("state,last_error_code,lease_until").eq("notification_id", row.id).eq("device_id", target.id).maybeSingle();
        if (previousError) throw new Error("PREFERENCE_PREVIOUS_DELIVERY_LOOKUP_FAILED");
        if (enabled) {
          if (previous && ["sent", "received", "read", "action_done"].includes(previous.state)) continue;
          if (previous?.state === "processing" && previous.lease_until && previous.lease_until > new Date().toISOString()) continue;
          if (previous?.state === "failed" && previous.last_error_code !== "PREFERENCE_DISABLED" && previous.last_error_code !== "FCM_TOKEN_UNREGISTERED") continue;
          const { error } = await admin.from("notification_deliveries").upsert({
            notification_id: row.id, device_id: target.id, recipient_user_id: appUserId,
            state: "queued", next_attempt_at: new Date().toISOString(), lease_until: null, last_error_code: null, updated_at: new Date().toISOString(),
          }, { onConflict: "notification_id,device_id" });
          if (error) throw new Error("PREFERENCE_DELIVERY_REQUEUE_FAILED");
        } else if (previous?.state === "queued") {
          const { error } = await admin.from("notification_deliveries").update({
            state: "failed", next_attempt_at: null, lease_until: null, last_error_code: "PREFERENCE_DISABLED", updated_at: new Date().toISOString(),
          }).eq("notification_id", row.id).eq("device_id", target.id).eq("state", "queued");
          if (error) throw new Error("PREFERENCE_DELIVERY_SUPPRESS_FAILED");
        }
      }
    }
    return json(200, { ok: true, updated_at: values.updated_at });
  } catch (error) { return json(401, { error: errorCode(error) }); }
});
