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
    const token = typeof body.fcm_token === "string" ? body.fcm_token : "";
    if (!deviceId || token.length < 20 || token.length > 4096 || /[\r\n]/.test(token)) return json(400, { error: "INVALID_DEVICE_OR_FCM_TOKEN" });
    const { device } = await activeSessionDevice(admin, user.id, sessionId, deviceId);
    const { error } = await admin.from("devices").update({
      fcm_token: token,
      fcm_token_updated_at: new Date().toISOString(),
      notifications_enabled: true,
    }).eq("id", device.id);
    if (error) throw new Error("FCM_TOKEN_SAVE_FAILED");
    const recentCutoff = new Date(Date.now() - 24 * 60 * 60_000).toISOString();
    const { data: pending, error: pendingError } = await admin.from("notifications")
      .select("id,app").eq("recipient_user_id", device.user_id).in("status", ["created", "sent"])
      .gte("created_at", recentCutoff).is("deleted_at", null)
      .order("created_at", { ascending: false }).limit(100);
    if (pendingError) throw new Error("FCM_PENDING_NOTIFICATIONS_LOOKUP_FAILED");
    for (const notification of pending ?? []) {
      if (notification.app && notification.app !== device.app) continue;
      const { data: previous, error: previousError } = await admin.from("notification_deliveries")
        .select("state,last_error_code,lease_until").eq("notification_id", notification.id).eq("device_id", device.id).maybeSingle();
      if (previousError) throw new Error("FCM_PREVIOUS_DELIVERY_LOOKUP_FAILED");
      if (previous && ["sent", "received", "read", "action_done"].includes(previous.state)) continue;
      if (previous?.state === "processing" && previous.lease_until && previous.lease_until > new Date().toISOString()) continue;
      if (previous?.state === "failed" && previous.last_error_code !== "FCM_TOKEN_UNREGISTERED") continue;
      const { error: queueError } = await admin.from("notification_deliveries").upsert({
        notification_id: notification.id, device_id: device.id, recipient_user_id: device.user_id,
        state: "queued", next_attempt_at: new Date().toISOString(), lease_until: null, last_error_code: null, updated_at: new Date().toISOString(),
      }, { onConflict: "notification_id,device_id" });
      if (queueError) throw new Error("FCM_PENDING_DELIVERY_QUEUE_FAILED");
    }
    return json(200, { ok: true });
  } catch (error) { return json(401, { error: errorCode(error) }); }
});
