import { createClient } from "https://esm.sh/@supabase/supabase-js@2.118.0";

type JsonValue = string | number | boolean | null | JsonValue[] | { [key: string]: JsonValue };
type JsonObject = { [key: string]: JsonValue };

function isJsonValue(value: unknown): value is JsonValue {
  if (value === null || typeof value === "string" || typeof value === "boolean") return true;
  if (typeof value === "number") return Number.isFinite(value);
  if (Array.isArray(value)) return value.every(isJsonValue);
  if (typeof value === "object") {
    return Object.values(value as Record<string, unknown>).every(isJsonValue);
  }
  return false;
}

function asJsonObject(value: unknown): JsonObject | null {
  return isJsonValue(value) && typeof value === "object" && value !== null && !Array.isArray(value)
    ? value as JsonObject
    : null;
}
const allowedOrigin = Deno.env.get("ADMIN_ALLOWED_ORIGIN") ?? "";
const headers={"Access-Control-Allow-Origin":allowedOrigin||"null","Access-Control-Allow-Headers":"authorization, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS","Vary":"Origin","Cache-Control":"no-store"};
const reply=(status:number,body:unknown)=>new Response(JSON.stringify(body),{status,headers:{...headers,"Content-Type":"application/json"}});
const validApps=["kiosko","bootik","zipple","naxa_services","cotiz","loyable","naxa_hotel"];
Deno.serve(async(req)=>{
  const origin=req.headers.get("Origin");
  if(!allowedOrigin || (origin && origin!==allowedOrigin))return reply(403,{error:"ADMIN_ORIGIN_NOT_ALLOWED"});
  if(req.method==="OPTIONS")return new Response("ok",{headers}); if(req.method!=="POST")return reply(405,{error:"METHOD_NOT_ALLOWED"});
  const auth=req.headers.get("Authorization")??"";const url=Deno.env.get("SUPABASE_URL"),anon=Deno.env.get("SUPABASE_ANON_KEY"),service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if(!auth.startsWith("Bearer ")||!url||!anon||!service)return reply(401,{error:"AUTH_REQUIRED"});
  const userClient=createClient(url,anon,{auth:{persistSession:false,autoRefreshToken:false},global:{headers:{Authorization:auth}}});
  const {data:authData,error:authError}=await userClient.auth.getUser();if(authError||!authData.user)return reply(401,{error:"INVALID_SESSION"});
  let claims:Record<string,unknown>;try{const p=auth.split(" ")[1].split(".")[1].replace(/-/g,"+").replace(/_/g,"/");claims=JSON.parse(atob(p.padEnd(Math.ceil(p.length/4)*4,"=")));}catch{return reply(401,{error:"INVALID_TOKEN"});}
  if(claims.aal!=="aal2")return reply(403,{error:"MFA_AAL2_REQUIRED"});
  const admin=createClient(url,service,{auth:{persistSession:false,autoRefreshToken:false}});
  const {data:user,error:userError}=await admin.from("users").select("id").eq("auth_user_id",authData.user.id).maybeSingle();if(userError||!user)return reply(403,{error:"ADMIN_DIRECTORY_RECORD_REQUIRED"});
  const {data:roles,error:roleError}=await admin.from("user_roles").select("id,organization_id,outlet_id,revoked_at,roles!inner(code)").eq("user_id",user.id).is("organization_id",null).is("outlet_id",null).is("revoked_at",null);
  if(roleError||!(roles??[]).some((r:any)=>r.roles?.code==="platform_admin"))return reply(403,{error:"GLOBAL_PLATFORM_ADMIN_REQUIRED"});
  let rawBody: unknown;try{rawBody=await req.json();}catch{return reply(400,{error:"INVALID_JSON"});}
  const body=asJsonObject(rawBody);if(!body)return reply(400,{error:"INVALID_JSON_OBJECT"});
  const action=String(body.action??"");const actor=String(user.id);
  try{
    if(action==="dashboard"){
      const {data,error}=await admin.rpc("admin_dashboard_metrics",{p_actor_user_id:actor});
      if(error)throw error;
      return reply(200,data??{});
    }
    if(action==="signature_incidents"){
      const {data,error}=await admin.from("app_signature_incidents").select("id,app,device_id,reported_certificate_sha256,reported_version_code,incident_code,occurred_at").order("occurred_at",{ascending:false}).limit(50);
      if(error)throw error;
      return reply(200,{items:data??[]});
    }
    if(action==="payments_list"){
      const filter=String(body.filter??"all");let q=admin.from("payments").select("id,provider,provider_transaction_id,amount_xaf,status,recognition_status,received_at,paid_at").eq("status","pending").is("deleted_at",null).order("received_at",{ascending:false}).limit(200);
      if(["recognized","unrecognized","ambiguous"].includes(filter))q=q.eq("recognition_status",filter);const {data,error}=await q;if(error)throw error;return reply(200,{items:data??[]});
    }
    if(action==="payment_review"){
      const {error}=await admin.rpc("admin_review_payment",{p_actor_user_id:actor,p_payment_id:String(body.payment_id),p_approve:body.approve===true,p_reason:String(body.reason??""),p_transaction_id:body.transaction_id?String(body.transaction_id):null});if(error)throw error;return reply(200,{ok:true});
    }
    if(action==="clients_list"){
      const term=String(body.query??"").trim();let q=admin.from("clients").select("id,organization_id,client_code,display_name,phone_e164,email,status,subscriptions(id,app,status,tier_code,expires_at,outlet_id),client_apps(app,enabled)").is("deleted_at",null).order("created_at",{ascending:false}).limit(100);
      if(term)q=q.or(`display_name.ilike.%${term}%,client_code.ilike.%${term}%,phone_e164.ilike.%${term}%`);const {data,error}=await q;if(error)throw error;
      const clientIds=(data??[]).map((c:any)=>c.id);
      const {data:assignments,error:assignmentError}=clientIds.length?await admin.from("client_outlets").select("client_id,outlet_id,organization_id").in("client_id",clientIds):{data:[],error:null};if(assignmentError)throw assignmentError;
      const outletIds=[...new Set([...(data??[]).flatMap((c:any)=>(c.subscriptions??[]).map((s:any)=>s.outlet_id).filter(Boolean)),...(assignments??[]).map((a:any)=>a.outlet_id)])];
      const {data:outlets,error:outletError}=outletIds.length?await admin.from("outlets").select("id,organization_id,name,address").in("id",outletIds).is("deleted_at",null):{data:[],error:null};if(outletError)throw outletError;
      const {data:payments,error:paymentError}=clientIds.length?await admin.from("payments").select("id,client_id,amount_xaf,status,provider,received_at,paid_at").in("client_id",clientIds).is("deleted_at",null).order("received_at",{ascending:false}).limit(500):{data:[],error:null};if(paymentError)throw paymentError;
      const items=(data??[]).map((c:any)=>({...c,outlets:(outlets??[]).filter((o:any)=>(assignments??[]).some((a:any)=>a.client_id===c.id&&a.outlet_id===o.id)||(c.subscriptions??[]).some((sub:any)=>sub.outlet_id===o.id)),payment_history:(payments??[]).filter((p:any)=>p.client_id===c.id).slice(0,10)}));return reply(200,{items});
    }
    if(action==="client_action"){
      const clientId=String(body.client_id??""),reason=String(body.reason??"");if(!clientId||reason.trim().length<4)throw Error("CLIENT_AND_REASON_REQUIRED");
      const {data:subs,error}=await admin.from("subscriptions").select("id,status,starts_at,expires_at,grace_days").eq("client_id",clientId).is("deleted_at",null);if(error)throw error;if(!subs?.length)throw Error("NO_ACTIVE_SUBSCRIPTION");
      if(body.action==="gift_month"){
        const subscriptionId=String(body.subscription_id??"");const months=Number(body.months??1);if(!subs.some((x:any)=>x.id===subscriptionId))throw Error("SUBSCRIPTION_REQUIRED");
        const {error:giftError}=await admin.rpc("admin_gift_subscription_months",{p_actor_user_id:actor,p_subscription_id:subscriptionId,p_months:months,p_reason:reason});if(giftError)throw giftError;
        return reply(200,{ok:true});
      }
      if(!["suspend","reactivate","extend_month"].includes(String(body.action)))throw Error("UNKNOWN_CLIENT_ACTION");
      const {data:affected,error:actionError}=await admin.rpc("admin_client_subscription_action",{p_actor_user_id:actor,p_client_id:clientId,p_action:String(body.action),p_reason:reason});if(actionError)throw actionError;return reply(200,{ok:true,subscriptions_affected:affected});
    }
    if(action==="promo_codes_list"){
      const {data,error}=await admin.from("promo_codes").select("id,code,discount_type,discount_value,starts_at,expires_at,max_redemptions,redemption_count,app,active").is("deleted_at",null).order("created_at",{ascending:false}).limit(200);if(error)throw error;return reply(200,{items:data??[]});
    }
    if(action==="promo_code_save"){
      const c=asJsonObject(body.promo);if(!c||!String(c.code??"").trim()||!["percent","fixed_xaf"].includes(String(c.discount_type))||!Number.isSafeInteger(Number(c.discount_value))||Number(c.discount_value)<=0||(c.discount_type==="percent"&&Number(c.discount_value)>100))throw Error("INVALID_PROMO_CODE");
      const app=c.app?String(c.app):null;if(app&&!validApps.includes(app))throw Error("INVALID_PROMO_APP");
      const {data:id,error}=await admin.rpc("admin_save_promo_code",{p_actor_user_id:actor,p_promo_id:c.id?String(c.id):null,p_code:String(c.code).trim().toUpperCase(),p_discount_type:String(c.discount_type),p_discount_value:Number(c.discount_value),p_starts_at:c.starts_at||null,p_expires_at:c.expires_at||null,p_max_redemptions:c.max_redemptions?Number(c.max_redemptions):null,p_app:app,p_active:c.active!==false});if(error)throw error;return reply(200,{ok:true,id});
    }
    if(action==="release_register"){
      const r=asJsonObject(body.release)??{};const app=String(r.app??""),version=Number(r.version_code),min=Number(r.min_supported_version_code);const hash=String(r.apk_sha256??"").toUpperCase(),cert=String(r.signing_certificate_sha256??"").toUpperCase(),urlValue=String(r.download_url??"");
      if(!validApps.includes(app)||!Number.isSafeInteger(version)||version<1||!Number.isSafeInteger(min)||min<1||min>version||!(/^[0-9A-F]{64}$/).test(hash)||!(/^[0-9A-F]{64}$/).test(cert)||!urlValue.startsWith("https://"))throw Error("SIGNED_RELEASE_METADATA_REQUIRED");
      const {data:releaseId,error}=await admin.rpc("admin_register_signed_release",{
        p_actor_user_id:actor,p_app:app,p_version_name:String(r.version_name??version),
        p_version_code:version,p_min_supported_version_code:min,p_is_mandatory:r.is_mandatory===true,
        p_apk_sha256:hash,p_certificate_sha256:cert,p_download_url:urlValue,
        p_release_notes:r.release_notes||{},p_apk_size_bytes:Number(r.apk_size_bytes)||null,
        p_signing_label:String(r.signing_label||`release-${app}`),
      });if(error)throw error;return reply(200,{ok:true,release_id:releaseId});
    }
    if(action==="plans_list"){
      const {data,error}=await admin.from("plans").select("id,app,tier_code,duration_days,price_xaf,features,active").is("deleted_at",null).order("app").order("tier_code");if(error)throw error;return reply(200,{items:data??[]});
    }
    if(action==="plans_update"){
      const rawItems=body.items;if(!Array.isArray(rawItems)||rawItems.length>100)throw Error("INVALID_PLAN_LIST");
      const items:JsonObject[]=[];
      for(const rawItem of rawItems){const item=asJsonObject(rawItem);if(!item||!item.id||!Number.isSafeInteger(Number(item.price_xaf))||Number(item.price_xaf)<0||!Number.isInteger(Number(item.duration_days))||Number(item.duration_days)<1)throw Error("INVALID_PLAN_VALUE");items.push(item);}
      const {data,error}=await admin.rpc("admin_update_plans",{p_actor_user_id:actor,p_items:items});if(error)throw error;return reply(200,{ok:true,updated:data});
    }
    if(action==="technical_save"){
      const rawNetworks=Array.isArray(body.networks)?body.networks:[];const rawParserRules=Array.isArray(body.parser_rules)?body.parser_rules:[];
      const networks:JsonObject[]=[];const parserRules:JsonObject[]=[];
      for(const rawNetwork of rawNetworks){const network=asJsonObject(rawNetwork);if(!network)throw Error("INVALID_NETWORK");networks.push(network);}
      for(const rawRule of rawParserRules){const rule=asJsonObject(rawRule);if(!rule)throw Error("INVALID_PARSER_RULE");parserRules.push(rule);}
      if(networks.length>100||parserRules.length>100)throw Error("TECHNICAL_LIST_LIMIT");
      for(const n of networks){if(!/^[a-z0-9_-]{2,40}$/i.test(String(n.code??""))||!String(n.display_name??"").trim())throw Error("INVALID_NETWORK");}
      for(const rule of parserRules){const serialized=JSON.stringify(rule.rule_definition??{});if(/\b(pin|otp|password|token|sms_body|raw_sms)\b/i.test(serialized))throw Error("SENSITIVE_PARSER_RULE_REJECTED");if(!rule.provider_code||!rule.rule_name||!Number.isInteger(Number(rule.version)))throw Error("INVALID_PARSER_RULE");}
      const {data,error}=await admin.rpc("admin_save_technical_catalog",{p_actor_user_id:actor,p_networks:networks,p_parser_rules:parserRules});if(error)throw error;return reply(200,{ok:true,updated:data});
    }
    if(action==="settings_get"){
      const {data,error}=await admin.from("admin_settings").select("setting_key,setting_value");if(error)throw error;return reply(200,{settings:Object.fromEntries((data??[]).map((r:any)=>[r.setting_key,r.setting_value]))});
    }
    if(action==="settings_save"){
      const settings=asJsonObject(body.settings);if(!settings)throw Error("INVALID_SETTINGS");const allowed=new Set(["app_prices_xaf","durations_days","discounts","promo_codes","offline_grace_days"]);for(const k of Object.keys(settings))if(!allowed.has(k))throw Error("SETTING_NOT_ALLOWED");
      const {data,error}=await admin.rpc("admin_save_settings",{p_actor_user_id:actor,p_settings:settings});if(error)throw error;return reply(200,{ok:true,updated:data});
    }
    if(action==="provision_client"){
      const payload=asJsonObject(body.payload);if(!payload)throw Error("INVALID_PROVISION_PAYLOAD");
      const {data,error}=await userClient.functions.invoke("admin-provision-account",{body:payload});if(error)throw error;return reply(200,{data});
    }
    if(action==="technical_lists"){
      const [networks,parsers,versions]=await Promise.all([admin.from("network_catalog").select("*").order("display_name"),admin.from("parser_rules").select("id,app,provider_code,version,rule_name,enabled,effective_from,effective_until").is("deleted_at",null),admin.from("app_versions").select("id,app,version_name,version_code,min_supported_version_code,release_channel,is_mandatory,apk_sha256,signing_certificate_sha256,download_url").is("deleted_at",null).order("version_code",{ascending:false})]);for(const x of [networks,parsers,versions])if(x.error)throw x.error;return reply(200,{networks:networks.data,parser_rules:parsers.data,app_versions:versions.data});
    }
    return reply(400,{error:"UNKNOWN_ACTION"});
  }catch(e){return reply(400,{error:e instanceof Error?e.message:"ADMIN_ACTION_FAILED"});}
});
