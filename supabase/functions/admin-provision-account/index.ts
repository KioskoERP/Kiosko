import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" },
});
const phonePattern = /^\+[1-9][0-9]{7,14}$/;
const passwordAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#";
function temporaryPassword(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(24));
  return Array.from(bytes, (value) => passwordAlphabet[value % passwordAlphabet.length]).join("");
}

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (request.method !== "POST") return json(405, { error: "METHOD_NOT_ALLOWED" });
  const authorization = request.headers.get("Authorization");
  const url = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!authorization?.startsWith("Bearer ") || !url || !anonKey || !serviceKey) {
    return json(401, { error: "AUTHENTICATION_REQUIRED" });
  }

  const caller = createClient(url, anonKey, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: authorization } },
  });
  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: userData, error: userError } = await caller.auth.getUser();
  if (userError || !userData.user) return json(401, { error: "INVALID_SESSION" });
  const token = authorization.slice("Bearer ".length);
  let aal = "";
  try { const part=token.split(".")[1].replace(/-/g,"+").replace(/_/g,"/"); const claims=JSON.parse(atob(part.padEnd(Math.ceil(part.length/4)*4,"="))); aal=String(claims.aal??""); } catch { return json(401,{error:"INVALID_SESSION_CLAIMS"}); }
  if (aal !== "aal2") return json(403,{error:"MFA_AAL2_REQUIRED"});

  let body: Record<string, unknown>;
  try { body = await request.json(); } catch { return json(400, { error: "INVALID_JSON" }); }
  const mode = body.mode;
  const fullName = String(body.full_name ?? "").trim();
  const phone = String(body.phone_e164 ?? "").trim();
  const email = String(body.email ?? "").trim().toLowerCase() || null;
  if (!fullName || !phonePattern.test(phone) || (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))) {
    return json(400, { error: "INVALID_IDENTITY" });
  }

  const organizationId = typeof body.organization_id === "string" ? body.organization_id : null;
  const outletId = typeof body.outlet_id === "string" ? body.outlet_id : null;
  const roleCode = mode === "staff" ? String(body.role_code ?? "") : "owner";
  if (mode !== "client" && mode !== "staff") return json(400, { error: "INVALID_MODE" });
  if (mode === "staff" && (!organizationId || !outletId || !["operator", "viewer"].includes(roleCode))) {
    return json(400, { error: "INVALID_STAFF_SCOPE" });
  }

  const { data: allowed, error: permissionError } = await caller.rpc("can_provision_account", {
    p_organization_id: organizationId,
    p_outlet_id: outletId,
    p_role_code: roleCode,
  });
  if (permissionError || allowed !== true) return json(403, { error: "PROVISIONING_NOT_ALLOWED" });

  if (mode === "client") {
    const required = ["organization_name", "organization_slug", "outlet_name", "outlet_code"];
    if (required.some((key) => !String(body[key] ?? "").trim()) || !Array.isArray(body.app_plans) || body.app_plans.length === 0) {
      return json(400, { error: "CLIENT_PROVISIONING_FIELDS_REQUIRED" });
    }
  }

  const password = temporaryPassword();
  const { data: created, error: createError } = await admin.auth.admin.createUser({
    phone,
    phone_confirm: true,
    password,
    ...(email ? { email, email_confirm: true } : {}),
    user_metadata: { display_name: fullName },
  });
  if (createError || !created.user) return json(400, { error: "AUTH_ACCOUNT_CREATION_FAILED" });

  const args = mode === "client" ? {
    p_auth_user_id: created.user.id,
    p_full_name: fullName,
    p_phone_e164: phone,
    p_email: email,
    p_organization_name: String(body.organization_name),
    p_organization_slug: String(body.organization_slug),
    p_outlet_name: String(body.outlet_name),
    p_outlet_code: String(body.outlet_code),
    p_app_plans: body.app_plans,
    p_trial_days: Number(body.trial_days ?? 0),
    p_discount_percent: Number(body.discount_percent ?? 0),
  } : {
    p_auth_user_id: created.user.id,
    p_full_name: fullName,
    p_phone_e164: phone,
    p_email: email,
    p_organization_id: organizationId,
    p_outlet_id: outletId,
    p_role_code: roleCode,
    p_granted_by_auth_user_id: userData.user.id,
  };

  const { data: finalized, error: finalizeError } = await admin.rpc(
    mode === "client" ? "finalize_client_account" : "finalize_staff_account",
    args,
  );
  if (finalizeError) {
    await admin.auth.admin.deleteUser(created.user.id);
    return json(422, { error: "ACCOUNT_DIRECTORY_CREATION_FAILED", code: finalizeError.code ?? null });
  }

  // This is shown once to the authorized creator. It is never logged, stored in app metadata or sent by SMS.
  return json(201, {
    auth_user_id: created.user.id,
    phone_e164: phone,
    temporary_password: password,
    must_change_password: true,
    profile: finalized,
    delivery: "HAND_TO_USER_SECURELY_NO_SMS",
  });
});
