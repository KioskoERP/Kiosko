import { activeSessionDevice, authenticatedUser, clients, cors, errorCode, json } from "../_shared/notification_auth.ts";

const allowedStates = new Set(["received", "read", "action_done"]);
Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return cors();
  if (request.method !== "POST") return json(405, { error: "METHOD_NOT_ALLOWED" });
  try {
    const authorization = request.headers.get("Authorization") ?? "";
    const { user, sessionId } = await authenticatedUser(clients(authorization).user, authorization);
    const { admin } = clients(authorization);
    const body = await request.json();
    const notificationId = typeof body.notification_id === "string" ? body.notification_id : "";
    const deviceId = typeof body.device_id === "string" ? body.device_id : "";
    const state = typeof body.state === "string" ? body.state : "";
    if (!notificationId || !deviceId || !allowedStates.has(state)) return json(400, { error: "INVALID_RECEIPT" });
    const { appUserId, device } = await activeSessionDevice(admin, user.id, sessionId, deviceId);
    const { data: notification, error: notificationError } = await admin.from("notifications")
      .select("id,recipient_user_id,app,action_key").eq("id", notificationId).eq("recipient_user_id", appUserId).is("deleted_at", null).single();
    if (notificationError || !notification) return json(404, { error: "NOTIFICATION_NOT_FOUND" });
    if (notification.app !== null && notification.app !== device.app) return json(403, { error: "NOTIFICATION_APP_SCOPE_MISMATCH" });
    if (state === "action_done" && !notification.action_key) return json(409, { error: "NO_REPLAYABLE_ACTION" });
    const { error: receiptError } = await admin.rpc("advance_notification_receipt", {
      p_notification_id: notificationId,
      p_device_id: device.id,
      p_recipient_user_id: appUserId,
      p_state: state,
    });
    if (receiptError) throw new Error("NOTIFICATION_RECEIPT_SAVE_FAILED");
    return json(200, { ok: true });
  } catch (error) { return json(401, { error: errorCode(error) }); }
});
