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
    if (!deviceId) return json(400, { error: "DEVICE_ID_REQUIRED" });
    const { device } = await activeSessionDevice(admin, user.id, sessionId, deviceId);
    const { error } = await admin.from("devices").update({
      fcm_token: null,
      fcm_token_updated_at: new Date().toISOString(),
      notifications_enabled: false,
    }).eq("id", device.id);
    if (error) throw new Error("FCM_TOKEN_REVOKE_FAILED");
    const { error: deliveryError } = await admin.from("notification_deliveries")
      .update({ state: "failed", next_attempt_at: null, lease_until: null, last_error_code: "FCM_TOKEN_REVOKED", updated_at: new Date().toISOString() })
      .eq("device_id", device.id).eq("state", "queued");
    if (deliveryError) throw new Error("FCM_DELIVERY_REVOKE_FAILED");
    return json(200, { ok: true });
  } catch (error) { return json(401, { error: errorCode(error) }); }
});
