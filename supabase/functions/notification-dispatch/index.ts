import { clients, cors, errorCode, json } from "../_shared/notification_auth.ts";
import { fcmAccessToken, quietHoursEnd, sendFcmData } from "../_shared/fcm.ts";

const allowedApps = new Set(["kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"]);

async function updateUnclaimedDelivery(
  admin: ReturnType<typeof clients>["admin"],
  previous: { id: string; state: string },
  values: Record<string, unknown>,
  now: string,
) {
  let update = admin.from("notification_deliveries").update(values).eq("id", previous.id);
  if (previous.state === "queued") update = update.eq("state", "queued");
  else if (previous.state === "processing") {
    update = update.eq("state", "processing").or(`lease_until.lte.${now},lease_until.is.null`);
  } else return { error: null };
  return await update;
}

async function dispatch(admin: ReturnType<typeof clients>["admin"], notificationId: string, fcm: { projectId: string; accessToken: string }) {
  const { data: notification, error } = await admin.from("notifications").select(
    "id,recipient_user_id,app,event_key,title_key,body_key,payload,category,is_critical,status,deleted_at",
  ).eq("id", notificationId).is("deleted_at", null).single();
  if (error || !notification) return { id: notificationId, state: "not_found" };
  const { data: devices, error: devicesError } = await admin.from("devices").select(
    "id,device_id,app,organization_id,outlet_id,fcm_token,notifications_enabled,revoked_at,deleted_at",
  ).eq("user_id", notification.recipient_user_id).is("revoked_at", null).is("deleted_at", null).not("fcm_token", "is", null);
  if (devicesError) throw new Error("DEVICE_LOOKUP_FAILED");
  let sent = 0;
  let deferred = 0;
  let failed = 0;
  const now = new Date().toISOString();

  for (const device of devices ?? []) {
    if (!device.fcm_token) continue;
    if (notification.app && device.app !== notification.app) continue;

    const { data: previous, error: previousError } = await admin.from("notification_deliveries")
      .select("id,state,attempt_count,next_attempt_at,lease_until,last_error_code")
      .eq("notification_id", notification.id).eq("device_id", device.id).maybeSingle();
    if (previousError) throw new Error("PREVIOUS_DELIVERY_LOOKUP_FAILED");
    if (!previous) continue; // The notification trigger must have created the device row.
    if (["sent", "received", "read", "action_done"].includes(previous.state)) continue;
    if (previous.state === "failed" && !["PREFERENCE_DISABLED", "FCM_TOKEN_UNREGISTERED"].includes(previous.last_error_code ?? "")) continue;

    // The server remains authoritative even when an Android client has stale local state.
    // Use the same private SQL predicate as sync-batch, including status, starts_at, grace_days
    // and the once-per-period 24-hour provisional grant.
    const { data: subscriptionRows, error: subscriptionError } = await admin.from("subscriptions")
      .select("id,outlet_id")
      .eq("organization_id", device.organization_id)
      .eq("app", device.app)
      .is("deleted_at", null)
      .order("expires_at", { ascending: false })
      .limit(20);
    if (subscriptionError) throw new Error("SUBSCRIPTION_LOOKUP_FAILED");
    const matchedSubscription = (subscriptionRows ?? []).find((row) =>
      (row.outlet_id ?? null) === (device.outlet_id ?? null));
    let subscriptionAllowed = false;
    if (matchedSubscription?.id) {
      const { data: allowed, error: accessError } = await admin.rpc("internal_subscription_access_allowed", {
        p_subscription_id: matchedSubscription.id, p_at: now,
      });
      if (accessError) throw new Error("SUBSCRIPTION_ACCESS_CHECK_FAILED");
      subscriptionAllowed = allowed === true;
    }
    if (!subscriptionAllowed) {
      const suppressed = await updateUnclaimedDelivery(admin, previous, {
        state: "failed", next_attempt_at: null, lease_until: null,
        last_error_code: "SUBSCRIPTION_BLOCKED", updated_at: now,
      }, now);
      if (suppressed.error) throw new Error("SUBSCRIPTION_DELIVERY_SUPPRESS_FAILED");
      continue;
    }
    if (previous.state === "processing" && previous.lease_until && previous.lease_until > now) continue;

    if (device.notifications_enabled === false) {
      const suppressed = await updateUnclaimedDelivery(admin, previous, {
        state: "failed", next_attempt_at: null, lease_until: null,
        last_error_code: "NOTIFICATIONS_DISABLED", updated_at: now,
      }, now);
      if (suppressed.error) throw new Error("DELIVERY_SUPPRESS_FAILED");
      continue;
    }

    const isCritical = notification.is_critical === true || notification.category === "critical";
    let preference: Record<string, unknown> | null = null;
    if (!isCritical) {
      let specificQuery = admin.from("notification_preferences").select(
        "enabled,quiet_hours_start,quiet_hours_end,quiet_hours_timezone",
      ).eq("user_id", notification.recipient_user_id).eq("category", notification.category).is("deleted_at", null);
      specificQuery = notification.app ? specificQuery.eq("app", notification.app) : specificQuery.is("app", null);
      const { data: specific } = await specificQuery.maybeSingle();
      const { data: global } = await admin.from("notification_preferences").select(
        "enabled,quiet_hours_start,quiet_hours_end,quiet_hours_timezone",
      ).eq("user_id", notification.recipient_user_id).eq("category", notification.category).is("app", null).is("deleted_at", null).maybeSingle();
      preference = specific ?? global ?? null;
      if (preference?.enabled === false) {
        const suppressed = await updateUnclaimedDelivery(admin, previous, {
          state: "failed", next_attempt_at: null, lease_until: null,
          last_error_code: "PREFERENCE_DISABLED", updated_at: now,
        }, now);
        if (suppressed.error) throw new Error("PREFERENCE_DELIVERY_SUPPRESS_FAILED");
        continue;
      }
      const until = quietHoursEnd(
        typeof preference?.quiet_hours_start === "string" ? preference.quiet_hours_start : null,
        typeof preference?.quiet_hours_end === "string" ? preference.quiet_hours_end : null,
        typeof preference?.quiet_hours_timezone === "string" ? preference.quiet_hours_timezone : "Africa/Douala",
      );
      if (until) {
        const deferredUpdate = await updateUnclaimedDelivery(admin, previous, {
          state: "queued", next_attempt_at: until.toISOString(), lease_until: null,
          last_error_code: null, updated_at: now,
        }, now);
        if (deferredUpdate.error) throw new Error("DELIVERY_DEFER_FAILED");
        deferred++;
        continue;
      }
    }

    const eligible = previous.state === "queued"
      ? (!previous.next_attempt_at || previous.next_attempt_at <= now)
      : previous.state === "processing" && (!previous.lease_until || previous.lease_until <= now);
    if (!eligible) continue;
    const attempt = Number(previous.attempt_count ?? 0) + 1;
    const leaseUntil = new Date(Date.now() + 120_000).toISOString();
    let claim = admin.from("notification_deliveries").update({
      state: "processing", attempt_count: attempt, last_attempt_at: now,
      lease_until: leaseUntil, next_attempt_at: null, last_error_code: null, updated_at: now,
    }).eq("id", previous.id);
    if (previous.state === "queued") claim = claim.eq("state", "queued").or(`next_attempt_at.lte.${now},next_attempt_at.is.null`);
    else claim = claim.eq("state", "processing").or(`lease_until.lte.${now},lease_until.is.null`);
    const { data: claimedRows, error: claimError } = await claim.select("id");
    if (claimError) throw new Error("DELIVERY_CLAIM_FAILED");
    if (!claimedRows || claimedRows.length !== 1) continue;
    // Data-only payload is deliberately minimal: no names, phone numbers,
    // raw messages, financial payloads, access tokens or user-supplied fields.
    const data = {
      notification_id: String(notification.id),
      event_key: String(notification.event_key),
      category: String(notification.category),
      title_key: String(notification.title_key),
      body_key: String(notification.body_key),
      app_code: String(notification.app ?? device.app),
      critical: isCritical ? "true" : "false",
    };
    const result = await sendFcmData(fcm.projectId, fcm.accessToken, device.fcm_token, data);
    if (result.ok) {
      await admin.from("notification_deliveries").update({
        state: "sent", sent_at: now, lease_until: null,
        next_attempt_at: null, last_error_code: null, updated_at: now,
      }).eq("id", previous.id).eq("state", "processing");
      sent++;
    } else {
      const responseText = JSON.stringify(result.result);
      const tokenInvalid = result.status === 404 || /UNREGISTERED|registration-token-not-registered/i.test(responseText);
      const code = tokenInvalid ? "FCM_TOKEN_UNREGISTERED" : `FCM_HTTP_${result.status}`;
      if (tokenInvalid) await admin.from("devices").update({ fcm_token: null, fcm_token_updated_at: now }).eq("id", device.id);
      const retryAt = new Date(Date.now() + Math.min(6 * 60 * 60_000, 30_000 * (2 ** Math.min(attempt - 1, 10))));
      await admin.from("notification_deliveries").update({
        state: tokenInvalid ? "failed" : "queued", lease_until: null,
        next_attempt_at: tokenInvalid ? null : retryAt.toISOString(),
        last_error_code: code, updated_at: now,
      }).eq("id", previous.id).eq("state", "processing");
      failed++;
    }
  }

  if (sent > 0 && notification.status === "created") {
    await admin.from("notifications").update({ status: "sent", sent_at: now, updated_at: now, last_error_code: null }).eq("id", notification.id);
  }
  return { id: notification.id, sent, deferred, failed };
}

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return cors();
  if (request.method !== "POST") return json(405, { error: "METHOD_NOT_ALLOWED" });
  try {
    const authorization = request.headers.get("Authorization") ?? "";
    const { service, admin } = clients(authorization);
    if (authorization !== `Bearer ${service}`) return json(401, { error: "INTERNAL_SERVICE_AUTH_REQUIRED" });
    const body = await request.json();
    const ids: string[] = [];
    if (typeof body.notification_id === "string") ids.push(body.notification_id);
    else {
      const now = new Date().toISOString();
      const [queued, expired] = await Promise.all([
        admin.from("notification_deliveries").select("notification_id")
          .eq("state", "queued").or(`next_attempt_at.lte.${now},next_attempt_at.is.null`).limit(100),
        admin.from("notification_deliveries").select("notification_id")
          .eq("state", "processing").or(`lease_until.lte.${now},lease_until.is.null`).limit(100),
      ]);
      if (queued.error || expired.error) throw new Error("DUE_NOTIFICATION_LOOKUP_FAILED");
      for (const row of [...(queued.data ?? []), ...(expired.data ?? [])]) {
        if (!ids.includes(row.notification_id) && ids.length < 100) ids.push(row.notification_id);
      }
    }
    if (ids.length === 0) return json(200, { processed: [] });
    if (ids.length > 100) return json(400, { error: "TOO_MANY_NOTIFICATION_IDS" });
    const fcm = await fcmAccessToken();
    const results = [];
    for (const id of ids) results.push(await dispatch(admin, id, fcm));
    return json(200, { processed: results });
  } catch (error) { return json(500, { error: errorCode(error) }); }
});
