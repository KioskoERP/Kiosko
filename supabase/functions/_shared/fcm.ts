const enc = new TextEncoder();
const b64url = (bytes: Uint8Array) => btoa(String.fromCharCode(...bytes)).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
const utf8b64url = (value: string) => b64url(enc.encode(value));

export function quietHoursEnd(
  start: string | null,
  end: string | null,
  timezone: string,
  now = new Date(),
): Date | null {
  if (!start || !end || start === end) return null;
  try {
    const format = new Intl.DateTimeFormat("en-GB", {
      timeZone: timezone, hour: "2-digit", minute: "2-digit", hourCycle: "h23",
    });
    const parts = Object.fromEntries(format.formatToParts(now).map((part) => [part.type, part.value]));
    const current = Number(parts.hour) * 60 + Number(parts.minute);
    const [sh, sm] = start.split(":").map(Number);
    const [eh, em] = end.split(":").map(Number);
    const from = sh * 60 + sm;
    const to = eh * 60 + em;
    const quiet = from < to ? current >= from && current < to : current >= from || current < to;
    if (!quiet) return null;
    // Use a conservative one-minute retry beyond the configured end. The dispatcher
    // re-evaluates the window in the same IANA timezone before sending.
    return new Date(now.getTime() + 60_000);
  } catch { return null; }
}

export async function fcmAccessToken() {
  const raw = Deno.env.get("FCM_SERVICE_ACCOUNT_JSON");
  if (!raw) throw new Error("FCM_SERVICE_ACCOUNT_JSON_MISSING");
  let account: { project_id?: string; client_email?: string; private_key?: string; token_uri?: string };
  try { account = JSON.parse(raw); } catch { throw new Error("FCM_SERVICE_ACCOUNT_INVALID"); }
  if (!account.project_id || !account.client_email || !account.private_key) throw new Error("FCM_SERVICE_ACCOUNT_INCOMPLETE");
  const tokenUri = account.token_uri ?? "https://oauth2.googleapis.com/token";
  if (tokenUri !== "https://oauth2.googleapis.com/token") throw new Error("FCM_INVALID_TOKEN_URI");
  const pem = account.private_key.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const derString = atob(pem);
  const der = Uint8Array.from(derString, (char) => char.charCodeAt(0));
  const key = await crypto.subtle.importKey(
    "pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"],
  );
  const now = Math.floor(Date.now() / 1000);
  const header = utf8b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = utf8b64url(JSON.stringify({
    iss: account.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: tokenUri,
    iat: now,
    exp: now + 3600,
  }));
  const unsigned = `${header}.${claim}`;
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(unsigned)));
  const assertion = `${unsigned}.${b64url(signature)}`;
  const response = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  if (!response.ok) throw new Error("FCM_OAUTH_TOKEN_FAILED");
  const token = await response.json();
  if (typeof token.access_token !== "string") throw new Error("FCM_OAUTH_TOKEN_MISSING");
  return { projectId: account.project_id, accessToken: token.access_token };
}

export async function sendFcmData(
  projectId: string,
  accessToken: string,
  deviceToken: string,
  data: Record<string, string>,
) {
  const response = await fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ message: {
      token: deviceToken,
      data,
      android: { priority: "HIGH", ttl: "3600s" },
    } }),
  });
  const result = await response.json().catch(() => ({}));
  return { ok: response.ok, status: response.status, result };
}
