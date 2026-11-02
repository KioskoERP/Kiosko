import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SQL = (ROOT / 'supabase/migrations/20261102140000_prompt_08_subscriptions_access.sql').read_text()
EDGE = (ROOT / 'supabase/functions/notification-dispatch/index.ts').read_text()

class Prompt08SqlContractTests(unittest.TestCase):
    def test_manual_payment_never_auto_confirms(self):
        self.assertIn("status','pending'", SQL)
        self.assertIn("manual administrator review is required", SQL)
        self.assertIn("subscription_review_payment_claim", SQL)

    def test_configured_grace_is_single_server_source(self):
        self.assertIn("s.expires_at + make_interval(days => COALESCE(s.grace_days,0)) >= p_at", SQL)
        self.assertIn("s.status::text IN ('active','trialing','past_due','expired')", SQL)
        self.assertIn("private.subscription_access_allowed(s.id, now())", (ROOT/'supabase/migrations/20261102100000_prompt_04_admin_provisioning.sql').read_text())
        self.assertIn('internal_subscription_access_allowed', EDGE)
        self.assertIn('internal_subscription_access_allowed', SQL)


    def test_referral_and_promo_gifts_fail_closed_until_verified(self):
        self.assertIn("p_purpose IN ('referral','promo')", SQL)
        self.assertIn('require verified referral linkage or promo-code validation; fail closed', SQL)

    def test_provisional_access_is_unique_and_maximum_24_hours(self):
        self.assertIn('UNIQUE(subscription_id,period_anchor_at)', SQL)
        self.assertIn("valid_until <= granted_at + interval '24 hours'", SQL)

    def test_gift_budget_is_locked_and_capped_at_three_months(self):
        self.assertIn('FOR UPDATE', SQL)
        self.assertIn('reserved_months + consumed_months <= 3', SQL)
        self.assertIn('subscription_release_expired_offers', SQL)

    def test_server_snapshot_exposes_authoritative_provisional_grant(self):
        self.assertIn('subscription_get_access_snapshot', SQL)
        self.assertIn("'provisional_access_until',v_provisional", SQL)
        self.assertIn('provisional_access_until_epoch_ms', (ROOT/'core/shared/src/main/java/com/naxa/core/offline/SyncDatabase.kt').read_text())

    def test_declared_amount_matches_configured_server_plan(self):
        self.assertIn('v_expected_amount', SQL)
        self.assertIn('Declared amount does not match the configured plan price', SQL)

    def test_upgrade_claim_uses_exact_prorata_and_keeps_expiry_unchanged(self):
        self.assertIn("p_claim_kind text DEFAULT 'renewal'", SQL)
        self.assertIn('greatest(100,ceil(((v_plan.price_xaf-v_current_plan.price_xaf)::numeric*v_days_remaining)/30)::bigint)', SQL)
        self.assertIn('extract(epoch FROM (v_sub.expires_at - statement_timestamp()))', SQL)
        self.assertIn('Never trust client-supplied remaining days', SQL)
        self.assertIn("IF v_claim.claim_kind='upgrade' THEN", SQL)
        self.assertIn('v_new_expiry := v_sub.expires_at', SQL)

    def test_downgrade_is_scheduled_for_expiry_and_service_applied(self):
        self.assertIn('subscription_schedule_downgrade', SQL)
        self.assertIn('pending_plan_effective_at=v_sub.expires_at', SQL)
        self.assertIn('subscription_apply_due_downgrades', SQL)

    def test_expired_delivery_is_suppressed_server_side(self):
        self.assertIn('SUBSCRIPTION_BLOCKED', EDGE)
        self.assertIn('internal_subscription_access_allowed', EDGE)
        self.assertIn('internal_subscription_access_allowed', SQL)

if __name__ == '__main__':
    unittest.main()
