#!/usr/bin/env python3
"""Optional Chromium UI journey using a deterministic in-memory Supabase stub.

This is not a Supabase/AAL2 security test. The test deliberately removes CSP only
from the in-memory HTML fixture so Playwright can inject the mocked ES module; the
production admin-web files and their CSP remain unchanged.
Requires Python Playwright and a Chromium executable.
"""
from __future__ import annotations

import json
import os
import re
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
ADMIN = ROOT / "admin-web"


def main() -> None:
    html = (ADMIN / "index.html").read_text(encoding="utf-8")
    css = (ADMIN / "styles.css").read_text(encoding="utf-8")
    js = (ADMIN / "src/admin.js").read_text(encoding="utf-8")
    fr = json.loads((ADMIN / "i18n/fr.json").read_text(encoding="utf-8"))
    en = json.loads((ADMIN / "i18n/en.json").read_text(encoding="utf-8"))

    js = js.replace(
        'import { createClient } from "https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2/+esm";',
        "const createClient = () => window.__mockClient;",
    )
    if "const languageDictionaries = await Promise.all(" not in js:
        raise AssertionError("Admin i18n loader marker not found")
    start = js.index("const languageDictionaries = await Promise.all(")
    end = js.index("let adminLanguage=", start)
    dictionaries = json.dumps({"fr": fr, "en": en}, ensure_ascii=False)
    js = js[:start] + f"const dictionaries={dictionaries};\n" + js[end:]

    # CSP is removed only from the in-memory fixture to allow injection of the mocked module.
    html = re.sub(
        r'<meta[^>]+http-equiv=["\']Content-Security-Policy["\'][^>]*>',
        "",
        html,
        flags=re.IGNORECASE,
    )
    html = html.replace('<link rel="manifest" href="manifest.webmanifest">', "")
    html = html.replace('<link rel="stylesheet" href="styles.css">', f"<style>{css}</style>")
    html = html.replace(
        '<script src="config.js"></script><script type="module" src="src/admin.js"></script>',
        "",
    )

    fixture = r'''
window.KIOSKO_ADMIN_CONFIG={supabaseUrl:"https://kiosko-test.supabase.co",supabasePublishableKey:"test-key",adminFunction:"admin-console"};
Object.defineProperty(window,"localStorage",{value:{getItem:()=>null,setItem:()=>{}},configurable:true});
const calls=[];window.__mockCalls=calls;window.prompt=()=>"Justification de recette";window.alert=()=>{};
const plan=[{id:"plan-1",app:"kiosko",tier_code:"standard",duration_days:30,price_xaf:45000,active:true}];
window.__mockClient={
 auth:{signInWithPassword:async()=>({error:null}),mfa:{listFactors:async()=>({data:{totp:[{id:"factor-test",status:"verified"}]},error:null}),challenge:async()=>({data:{id:"challenge-test"},error:null}),verify:async()=>({error:null}),getAuthenticatorAssuranceLevel:async()=>({data:{currentLevel:"aal2"},error:null})},signOut:async()=>({error:null}),getSession:async()=>({data:{session:null}})},
 functions:{invoke:async(_fn,{body})=>{calls.push(body.action);const r={
 dashboard:{active_clients:12,month_revenue_xaf:45000,active_trials:2,expiring_7_days:1,pending_payments:1,month_churn:0},
 signature_incidents:{items:[]},
 payments_list:{items:[{id:"pay-1",provider:"Orange Money",amount_xaf:45000,status:"pending",recognition_status:"recognized",received_at:"2026-11-02T10:00:00Z",provider_transaction_id:"TX-1"}]},
 clients_list:{items:[{id:"client-1",client_code:"CL-1",display_name:"Client Test",phone_e164:"+237600000000",status:"active",client_apps:[{app:"kiosko",enabled:true}],subscriptions:[{id:"sub-1",app:"kiosko",status:"active",expires_at:"2026-12-01"}],outlets:[{name:"Point test",address:{latitude:3.86,longitude:11.52}}],payment_history:[{amount_xaf:45000,status:"matched"}]}]},
 plans_list:{items:plan},settings_get:{settings:{}},technical_lists:{networks:[],parser_rules:[],app_versions:[]},promo_codes_list:{items:[]}
 };return {data:r[body.action]??{ok:true},error:null};}}
};
'''

    browser_args = ["--no-sandbox", "--disable-dev-shm-usage"]
    executable = os.environ.get("CHROMIUM_PATH")
    with sync_playwright() as playwright:
        launch_options = {"headless": True, "args": browser_args}
        if executable:
            launch_options["executable_path"] = executable
        browser = playwright.chromium.launch(**launch_options)
        page = browser.new_page(viewport={"width": 1280, "height": 900})
        page_errors: list[str] = []
        page.on("pageerror", lambda exc: page_errors.append(str(exc)))
        page.set_content(html, wait_until="domcontentloaded")
        page.add_script_tag(content=fixture)
        page.add_script_tag(content=js, type="module")

        page.locator("#email").fill("admin@example.test")
        page.locator("#password").fill("test-password")
        page.locator("#login-button").click()
        page.wait_for_function("document.querySelector('#mfa-panel').hidden === false")
        page.locator("#totp-code").fill("123456")
        page.locator("#mfa-button").click()
        page.wait_for_function("document.querySelector('#workspace').hidden === false")
        assert page.locator("#kpis .kpi").count() == 6

        page.locator('[data-view="payments"]').click()
        page.wait_for_function("document.querySelectorAll('#payments-list .record').length === 1")
        page.locator('#payments-list button').first.click()
        page.wait_for_function("window.__mockCalls.includes('payment_review')")

        page.locator('[data-view="clients"]').click()
        page.wait_for_function("document.querySelectorAll('#clients-list .record').length === 1")
        assert "Client Test" in page.locator("#clients-list").inner_text()
        page.locator('#clients-list button').first.click()
        page.wait_for_function("window.__mockCalls.includes('extend_month')")

        page.locator('[data-view="settings"]').click()
        page.wait_for_function("document.querySelectorAll('#plans-list input[data-plan-id]').length === 2")
        page.locator("#save-settings").click()
        page.wait_for_function("window.__mockCalls.includes('settings_save')")
        page.locator("#save-plans").click()
        page.wait_for_function("window.__mockCalls.includes('plans_update')")
        page.locator("#save-technical").click()
        page.wait_for_function("window.__mockCalls.includes('technical_save')")

        expected = {
            "dashboard", "signature_incidents", "payments_list", "payment_review",
            "plans_list", "clients_list", "extend_month", "settings_get",
            "technical_lists", "promo_codes_list", "settings_save", "plans_update",
            "technical_save",
        }
        calls = set(page.evaluate("window.__mockCalls"))
        assert expected.issubset(calls), sorted(expected - calls)
        assert not page_errors, page_errors
        print(
            "Chromium UI mock journey PASS: login, MFA/AAL2 stub, six KPI, payment review, "
            "client action and settings/catalogue save. Supabase network/security not tested."
        )
        browser.close()


if __name__ == "__main__":
    main()
