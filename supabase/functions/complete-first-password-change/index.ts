import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Cache-Control": "no-store",
};
const respond = (status: number, value: unknown) => new Response(
  JSON.stringify(value),
  { status, headers: { ...headers, "Content-Type": "application/json" } },
);

Deno.serve(async (request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers });
  if (request.method !== "POST") return respond(405, { error: "METHOD_NOT_ALLOWED" });

  const authorization = request.headers.get("Authorization") ?? "";
  const token = authorization.startsWith("Bearer ") ? authorization.slice(7).trim() : "";
  const url = Deno.env.get("SUPABASE_URL");
  const anon = Deno.env.get("SUPABASE_ANON_KEY");
  const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!token || !url || !anon || !service) {
    return respond(401, { error: "AUTHENTICATION_REQUIRED" });
  }

  let body: Record<string, unknown>;
  try {
    body = await request.json();
  } catch {
    return respond(400, { error: "INVALID_JSON" });
  }
  if (typeof body.new_password !== "string") {
    return respond(400, { error: "INVALID_PASSWORD" });
  }
  const password = body.new_password;
  if (password.length < 6 || password.length > 128) {
    return respond(400, { error: "PASSWORD_LENGTH_INVALID" });
  }

  // Validate the caller's bearer token explicitly; never trust a user ID from the request body.
  const userClient = createClient(url, anon, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: `Bearer ${token}` } },
  });
  const { data: identity, error: identityError } = await userClient.auth.getUser(token);
  if (identityError || !identity.user) return respond(401, { error: "INVALID_SESSION" });

  const { data: access, error: accessError } = await userClient.rpc("current_account_access_status");
  if (accessError) return respond(503, { error: "ACCOUNT_ACCESS_STATUS_UNAVAILABLE" });
  const accessStatus = Array.isArray(access) ? access[0] : access;
  if (!accessStatus) return respond(403, { error: "APPLICATION_ACCOUNT_NOT_PROVISIONED" });
  if (accessStatus.must_change_password !== true) {
    return respond(409, { error: "FIRST_PASSWORD_CHANGE_NOT_REQUIRED" });
  }

  // Admin update is constrained to the user ID resolved from the validated caller JWT.
  // The client cannot select or override this ID.
  const admin = createClient(url, service, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { error: updateError } = await admin.auth.admin.updateUserById(identity.user.id, {
    password,
  });
  if (updateError) return respond(422, { error: "PASSWORD_CHANGE_FAILED" });

  const { error: gateError } = await admin.rpc("complete_first_password_change", {
    p_auth_user_id: identity.user.id,
  });
  if (gateError) {
    // The account remains gated; retrying with the new password safely finalizes this step.
    return respond(500, { error: "PASSWORD_GATE_FINALIZATION_FAILED" });
  }

  return respond(200, { status: "PASSWORD_CHANGED", next_action: "LOGIN_AGAIN" });
});
